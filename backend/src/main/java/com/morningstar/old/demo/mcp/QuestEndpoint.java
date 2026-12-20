package com.morningstar.old.demo.mcp;

import com.morningstar.old.demo.mcp.quest.Ontology.QuestProperties;
import com.morningstar.old.demo.mcp.quest.ReadOnlySqlValidator;

import lombok.Data;
import lombok.Getter;
import org.noear.solon.ai.annotation.ToolMapping;
import org.noear.solon.ai.mcp.McpChannel;
import org.noear.solon.ai.mcp.server.IMcpServerEndpoint;
import org.noear.solon.ai.mcp.server.annotation.McpServerEndpoint;
import org.noear.solon.annotation.Param;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.annotation.PreDestroy;
import javax.sql.DataSource;

import java.sql.ResultSetMetaData;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@McpServerEndpoint(channel = McpChannel.STREAMABLE, name = "quest", mcpEndpoint = "/mcp/quest")
@Component
public class QuestEndpoint implements IMcpServerEndpoint {

    @Getter
    private final DataSource questDataSource;

    @PreDestroy
    public void closeQuestDataSource() throws Exception {
        if (questDataSource instanceof AutoCloseable) {
            ((AutoCloseable) questDataSource).close();
        }
    }

    public QuestEndpoint(QuestProperties properties) {
        this.questDataSource = properties.getDatasource().initializeDataSourceBuilder().build();
    }

    @ToolMapping(name = "execute_sql", title = "执行只读查询", description = "执行一条只读查询，不允许多语句、写操作或行锁")
    public SqlQueryResult executeSql(
            @Param(name = "sql", description = "一条只读查询；重复的结果列名必须使用 AS 设置唯一别名") String sql
    ) {
        ReadOnlySqlValidator.validate(sql);

        JdbcTemplate jdbcTemplate = new JdbcTemplate(questDataSource);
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
            while (resultSet.next()) {
                Map<String, Object> row = new LinkedHashMap<>(columnCount);
                for (int i = 1; i <= columnCount; i++) {
                    row.put(types.get(i - 1).getName(), resultSet.getObject(i));
                }
                rows.add(row);
            }
            return new SqlQueryResult(types, rows);
        });
    }

    @Data
    public static class SqlColumn {
        private final String name;
        private final String type;
    }

    @Data
    public static class SqlQueryResult {
        @Param(description = "列类型列表")
        private final List<SqlColumn> types;
        @Param(description = "按列名组织的行对象列表")
        private final List<Map<String, Object>> rows;
    }
}
