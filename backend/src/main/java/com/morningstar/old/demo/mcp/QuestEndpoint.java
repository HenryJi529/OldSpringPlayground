package com.morningstar.old.demo.mcp;

import com.morningstar.old.demo.mcp.quest.QuestProperties;
import com.morningstar.old.demo.mcp.quest.OntologySearchResult;
import com.morningstar.old.demo.mcp.quest.OntologySearchService;
import com.morningstar.old.demo.mcp.quest.ReadOnlySqlValidator;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import lombok.Data;
import lombok.Getter;
import org.noear.solon.ai.annotation.ToolMapping;
import org.noear.solon.ai.mcp.McpChannel;
import org.noear.solon.ai.mcp.server.IMcpServerEndpoint;
import org.noear.solon.ai.mcp.server.annotation.McpServerEndpoint;
import org.noear.solon.annotation.Param;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import javax.sql.DataSource;

import java.sql.ResultSetMetaData;
import java.sql.SQLException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@McpServerEndpoint(channel = McpChannel.STREAMABLE, name = "quest", mcpEndpoint = "/mcp/quest", enableOutputSchema = true)
@Component
public class QuestEndpoint implements IMcpServerEndpoint {

    @Getter
    private final DataSource questDataSource;

    private final QuestProperties questProperties;

    private final OntologySearchService ontologySearchService;

    @PreDestroy
    public void closeQuestDataSource() throws Exception {
        if (questDataSource instanceof AutoCloseable) {
            ((AutoCloseable) questDataSource).close();
        }
    }

    public QuestEndpoint(QuestProperties properties, OntologySearchService ontologySearchService) {
        this.questProperties = properties;
        this.questDataSource = buildQuestDataSource(properties);
        this.ontologySearchService = ontologySearchService;
    }

    private static DataSource buildQuestDataSource(QuestProperties properties) {
        DataSourceProperties datasource = properties.getDatasource();
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(datasource.getUrl());
        config.setUsername(datasource.getUsername());
        config.setPassword(datasource.getPassword());
        config.setDriverClassName(datasource.getDriverClassName());
        if (properties.getQueryTimeoutMs() > 0) {
            config.setConnectionInitSql("SET SESSION max_execution_time = " + properties.getQueryTimeoutMs());
        }
        return new HikariDataSource(config);
    }

    @ToolMapping(name = "search_ontology", title = "搜索本体子图",
            description = "根据业务关键词搜索 Concept 和 Property，返回相关 Table、Column、Enum 及 HAS_COLUMN、MAPS_TO、USE_ENUM 关系，用于准备只读 SQL；"
            + "Enum 的 mappings 给出码值到中文含义的映射，用于理解无语义码值并生成正确的筛选条件；"
            + "unmatchedKeywords 表示未可靠命中的关键词，可减少修饰词、换用上位术语或别名重试；"
            + "conceptRefinements 给出无直接表的父 Concept 及其直接子 Concept，应选择更具体的子概念继续搜索。")
    public OntologySearchResult searchOntology(
            @Param(description = "从用户问题中提取的业务关键词，例如 ['可用余额', '账户']；优先使用业务概念、属性名称或常见别名，不要传入完整句子") List<String> keywords,
            @Param(defaultValue = "2", description = "每个关键词最多模糊匹配多少个 Concept 或 Property，取值范围 1～4") Integer topK
    ){
        return ontologySearchService.search(keywords, topK);
    }

    @ToolMapping(name = "execute_sql", title = "执行只读查询",
            description = "执行一条只读查询，不允许多语句、写操作或行锁；"
                    + "返回 列类型列表、按列名组织的行对象列表，以及以毫秒计的耗时；"
                    + "单次最多返回有限行数，超出部分会被截断，并通过返回的 truncated 字段标记，此时应改用更精确的筛选或聚合以缩小结果集；"
                    + "查询还受服务端超时限制，超时会被中断，此时同样应该使用更精确的筛选或聚合；"
                    + "需要联表时，先通过 search_ontology 获取各表总记录数(rows)与DDL(definition)，行数少的表作驱动表，等值连接优先落在已建索引（主键/唯一/外键）的列上。"
    )
    public SqlQueryResult executeSql(
            @Param(description = "一条只读查询；重复的结果列名必须使用 AS 设置唯一别名") String sql
    ) {
        ReadOnlySqlValidator.validate(sql);

        int queryMaxRows = questProperties.getQueryMaxRows();
        JdbcTemplate jdbcTemplate = new JdbcTemplate(questDataSource);
        jdbcTemplate.setMaxRows(queryMaxRows + 1);
        long startTimeMillis = System.currentTimeMillis();
        try {
            return jdbcTemplate.query(sql, resultSet -> {
                ResultSetMetaData metaData = resultSet.getMetaData();
                int columnCount = metaData.getColumnCount();

                List<SqlColumn> types = new ArrayList<>(columnCount);
                Set<String> columnNames = new LinkedHashSet<>();
                for (int i = 1; i <= columnCount; i++) {
                    String columnName = metaData.getColumnLabel(i);
                    if (!columnNames.add(columnName)) {
                        throw new IllegalArgumentException("查询结果包含重复列名 [" + columnName
                                + "]，请使用 AS 为每列设置唯一别名");
                    }
                    types.add(new SqlColumn(columnName, metaData.getColumnTypeName(i)));
                }

                List<Map<String, Object>> rows = new ArrayList<>();
                boolean truncated = false;
                while (resultSet.next()) {
                    if (rows.size() >= queryMaxRows) {
                        truncated = true;
                        break;
                    }
                    Map<String, Object> row = new LinkedHashMap<>(columnCount);
                    for (int i = 1; i <= columnCount; i++) {
                        row.put(types.get(i - 1).getName(), resultSet.getObject(i));
                    }
                    rows.add(row);
                }
                long endTimeMillis = System.currentTimeMillis();
                return new SqlQueryResult(types, rows, (int) (endTimeMillis - startTimeMillis), truncated);
            });
        } catch (DataAccessException e) {
            if (isQueryTimeout(e)) {
                throw new IllegalArgumentException("查询超过服务端超时限制（" + questProperties.getQueryTimeoutMs()
                        + " 毫秒），请缩小查询范围或改用聚合", e);
            }
            throw e;
        }
    }

    private static boolean isQueryTimeout(DataAccessException e) {
        Throwable root = e.getRootCause();
        return root instanceof SQLException && ((SQLException) root).getErrorCode() == 3024;
    }

    @Data
    public static class SqlColumn {
        private final String name;
        private final String type;
    }

    @Data
    public static class SqlQueryResult {
        private final List<SqlColumn> types;
        private final List<Map<String, Object>> rows;
        private final int elapsedMs;
        private final boolean truncated;
    }
}
