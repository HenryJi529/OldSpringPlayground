package com.morningstar.old.demo.mcp;

import com.morningstar.old.demo.mcp.quest.Ontology;
import com.morningstar.old.demo.mcp.quest.Ontology.QuestProperties;
import com.morningstar.old.demo.mcp.quest.ReadOnlySqlValidator;
import com.morningstar.old.infra.util.StringSimilarityUtil;

import lombok.Data;
import lombok.Getter;
import org.jgrapht.Graph;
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
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@McpServerEndpoint(channel = McpChannel.STREAMABLE, name = "quest", mcpEndpoint = "/mcp/quest")
@Component
public class QuestEndpoint implements IMcpServerEndpoint {

    private static final double MIN_FUZZY_CONFIDENCE = 0.5d;

    @Getter
    private final DataSource questDataSource;

    private final Ontology ontology;

    @PreDestroy
    public void closeQuestDataSource() throws Exception {
        if (questDataSource instanceof AutoCloseable) {
            ((AutoCloseable) questDataSource).close();
        }
    }

    public QuestEndpoint(QuestProperties properties, Ontology ontology) {
        this.questDataSource = properties.getDatasource().initializeDataSourceBuilder().build();
        this.ontology = ontology;
    }

    @ToolMapping(name = "search_ontology", title = "搜索本体子图",
            description = "根据业务关键词搜索 Concept 和 Property，返回相关 Table、Column 及 HAS_COLUMN、MAPS_TO 关系，用于准备只读 SQL；"
            + "unmatchedKeywords 表示未可靠命中的关键词，可减少修饰词、换用上位术语或别名重试；"
            + "conceptRefinements 给出无直接表的父 Concept 及其直接子 Concept，应选择更具体的子概念继续搜索。")
    public OntologySearchResult searchOntology(
            @Param(description = "从用户问题中提取的业务关键词，例如 ['可用余额', '账户']；优先使用业务概念、属性名称或常见别名，不要传入完整句子") List<String> keywords,
            @Param(defaultValue = "2", description = "每个关键词最多模糊匹配多少个 Concept 或 Property，取值范围 1～4") Integer topK
    ){
        if (keywords == null || keywords.isEmpty()) {
            throw new IllegalArgumentException("关键词数组不能为空");
        }
        if( topK < 1 || topK > 4 ) {
            throw new IllegalArgumentException("topK 取值范围 1～4");
        }

        List<Ontology.GraphNode> candidates = new ArrayList<>();
        candidates.addAll(ontology.getConcepts());
        candidates.addAll(ontology.getProperties());

        List<OntologySearchResult.KeywordMatch> keywordMatches = new ArrayList<>();
        List<String> unmatchedKeywords = new ArrayList<>();
        for (String rawKeyword : keywords) {
            if (rawKeyword == null || rawKeyword.trim().isEmpty()) {
                throw new IllegalArgumentException("关键词不能为空白");
            }
            String keyword = rawKeyword.trim();
            List<OntologySearchResult.KeywordMatch> currentMatches = matchNames(keyword, candidates);
            if (currentMatches.isEmpty()) {
                currentMatches = matchAliases(keyword, candidates);
            }
            if (currentMatches.isEmpty()) {
                currentMatches = matchFuzzy(keyword, candidates, topK);
            }
            if (currentMatches.isEmpty()) {
                unmatchedKeywords.add(keyword);
            } else {
                keywordMatches.addAll(currentMatches);
            }
        }

        PhysicalSubgraph physicalSubgraph = buildPhysicalSubgraph(keywordMatches);
        return new OntologySearchResult(
                keywordMatches,
                unmatchedKeywords,
                buildConceptRefinements(keywordMatches),
                physicalSubgraph.getTables(),
                physicalSubgraph.getColumns(),
                physicalSubgraph.getConnections()
        );
    }

    private static List<OntologySearchResult.KeywordMatch> matchNames(
            String keyword, List<Ontology.GraphNode> candidates) {
        return candidates.stream()
                .filter(node -> keyword.equals(node.getName()))
                .map(node -> new OntologySearchResult.KeywordMatch(
                        keyword, node.getId(), OntologySearchResult.MatchType.EXACT_NAME))
                .collect(Collectors.toList());
    }

    private static List<OntologySearchResult.KeywordMatch> matchAliases(
            String keyword, List<Ontology.GraphNode> candidates) {
        return candidates.stream()
                .filter(node -> node.getAliases() != null
                        && node.getAliases().stream().anyMatch(keyword::equals))
                .map(node -> new OntologySearchResult.KeywordMatch(
                        keyword, node.getId(), OntologySearchResult.MatchType.EXACT_ALIAS))
                .collect(Collectors.toList());
    }

    private static List<OntologySearchResult.KeywordMatch> matchFuzzy(
            String keyword, List<Ontology.GraphNode> candidates, int topK) {
        Map<Ontology.GraphNode, Double> confidenceByNode = new LinkedHashMap<>();
        for (Ontology.GraphNode candidate : candidates) {
            List<String> texts = new ArrayList<>();
            texts.add(candidate.getName());
            if (candidate.getAliases() != null) {
                candidate.getAliases().stream().filter(Objects::nonNull).forEach(texts::add);
            }
            StringSimilarityUtil.Match best = StringSimilarityUtil.bestMatch(keyword, texts);
            if (best != null && best.getConfidence() >= MIN_FUZZY_CONFIDENCE) {
                confidenceByNode.put(candidate, best.getConfidence());
            }
        }

        return confidenceByNode.entrySet().stream()
                .sorted((left, right) -> Double.compare(right.getValue(), left.getValue()))
                .limit(topK)
                .map(entry -> new OntologySearchResult.KeywordMatch(
                        keyword, entry.getKey().getId(), OntologySearchResult.MatchType.FUZZY))
                .collect(Collectors.toList());
    }

    private PhysicalSubgraph buildPhysicalSubgraph(
            List<OntologySearchResult.KeywordMatch> keywordMatches) {
        Graph<Ontology.GraphNode, Ontology.GraphEdge> graph = ontology.getGraph();
        Set<Ontology.TableNode> selectedTables = new LinkedHashSet<>();
        Set<Ontology.ColumnNode> selectedColumns = new LinkedHashSet<>();

        for (OntologySearchResult.KeywordMatch match : keywordMatches) {
            Ontology.GraphNode node = ontology.getNodeById().get(match.getNodeId());
            if (node instanceof Ontology.PropertyNode) {
                Ontology.PropertyNode property = (Ontology.PropertyNode) node;
                for (Ontology.GraphEdge mapping : graph.incomingEdgesOf(property)) {
                    if (mapping.getType() != Ontology.EdgeType.MAPS_TO) {
                        continue;
                    }
                    Ontology.ColumnNode column =
                            (Ontology.ColumnNode) graph.getEdgeSource(mapping);
                    selectedColumns.add(column);
                    for (Ontology.GraphEdge ownership : graph.incomingEdgesOf(column)) {
                        if (ownership.getType() == Ontology.EdgeType.HAS_COLUMN) {
                            selectedTables.add(
                                    (Ontology.TableNode) graph.getEdgeSource(ownership));
                        }
                    }
                }
            } else if (node instanceof Ontology.ConceptNode) {
                Ontology.ConceptNode concept = (Ontology.ConceptNode) node;
                for (Ontology.GraphEdge realization : graph.incomingEdgesOf(concept)) {
                    if (realization.getType() == Ontology.EdgeType.REALIZES) {
                        Ontology.TableNode table =
                                (Ontology.TableNode) graph.getEdgeSource(realization);
                        selectedTables.add(table);
                        for (Ontology.GraphEdge ownership : graph.outgoingEdgesOf(table)) {
                            if (ownership.getType() == Ontology.EdgeType.HAS_COLUMN) {
                                selectedColumns.add(
                                        (Ontology.ColumnNode) graph.getEdgeTarget(ownership));
                            }
                        }
                    }
                }
            }
        }

        return new PhysicalSubgraph(selectedTables, selectedColumns,
                buildConnections(selectedTables, selectedColumns));
    }

    private List<OntologySearchResult.Connection> buildConnections(
            Set<Ontology.TableNode> tables, Set<Ontology.ColumnNode> columns) {
        Graph<Ontology.GraphNode, Ontology.GraphEdge> graph = ontology.getGraph();
        List<OntologySearchResult.Connection> connections = new ArrayList<>();

        for (Ontology.TableNode table : tables) {
            for (Ontology.ColumnNode column : columns) {
                Ontology.GraphEdge edge = graph.getEdge(table, column);
                if (edge != null && edge.getType() == Ontology.EdgeType.HAS_COLUMN) {
                    connections.add(new OntologySearchResult.Connection(
                            table.getId(), Ontology.EdgeType.HAS_COLUMN, column.getId()));
                }
            }
        }
        for (Ontology.ColumnNode column : columns) {
            for (Ontology.PropertyNode property : ontology.getProperties()) {
                Ontology.GraphEdge edge = graph.getEdge(column, property);
                if (edge != null && edge.getType() == Ontology.EdgeType.MAPS_TO) {
                    connections.add(new OntologySearchResult.Connection(
                            column.getId(), Ontology.EdgeType.MAPS_TO, property.getId()));
                }
            }
        }
        return connections;
    }

    private List<OntologySearchResult.ConceptRefinement> buildConceptRefinements(
            List<OntologySearchResult.KeywordMatch> keywordMatches) {
        Graph<Ontology.GraphNode, Ontology.GraphEdge> graph = ontology.getGraph();
        Map<String, OntologySearchResult.ConceptRefinement> refinementByParent = new LinkedHashMap<>();

        for (OntologySearchResult.KeywordMatch match : keywordMatches) {
            Ontology.GraphNode node = ontology.getNodeById().get(match.getNodeId());
            if (!(node instanceof Ontology.ConceptNode)) {
                continue;
            }
            Ontology.ConceptNode parent = (Ontology.ConceptNode) node;
            if (refinementByParent.containsKey(parent.getId())) {
                continue;
            }
            boolean realized = graph.incomingEdgesOf(parent).stream()
                    .anyMatch(edge -> edge.getType() == Ontology.EdgeType.REALIZES);
            if (realized) {
                continue;
            }

            List<Ontology.ConceptNode> children = ontology.getConcepts().stream()
                    .filter(candidate -> {
                        Ontology.GraphEdge edge = graph.getEdge(candidate, parent);
                        return edge != null && edge.getType() == Ontology.EdgeType.IS_A;
                    })
                    .collect(Collectors.toList());
            if (!children.isEmpty()) {
                refinementByParent.put(parent.getId(),
                        new OntologySearchResult.ConceptRefinement(parent, children));
            }
        }

        return new ArrayList<>(refinementByParent.values());
    }

    @ToolMapping(name = "execute_sql", title = "执行只读查询",
            description = "执行一条只读查询，不允许多语句、写操作或行锁；返回 列类型列表 与 按列名组织的行对象列表。")
    public SqlQueryResult executeSql(
            @Param(description = "一条只读查询；重复的结果列名必须使用 AS 设置唯一别名") String sql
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
        private final List<SqlColumn> types;
        private final List<Map<String, Object>> rows;
    }

    @Data
    private static class PhysicalSubgraph {
        private final Set<Ontology.TableNode> tables;
        private final Set<Ontology.ColumnNode> columns;
        private final List<OntologySearchResult.Connection> connections;
    }

    @Data
    public static class OntologySearchResult {
        private final List<KeywordMatch> keywordMatches;
        private final List<String> unmatchedKeywords;
        private final List<ConceptRefinement> conceptRefinements;
        private final Set<Ontology.TableNode> tables;
        private final Set<Ontology.ColumnNode> columns;
        private final List<Connection> connections;

        @Data
        public static class ConceptRefinement {
            private final Ontology.ConceptNode parent;
            private final List<Ontology.ConceptNode> children;
        }

        public enum MatchType {
            EXACT_NAME, // 关键词与节点正式名称完全相同
            EXACT_ALIAS, // 关键词与某个别名完全相同
            FUZZY,  // 最佳字符串相似度达到阈值，且排在TopK
        }

        @Data
        public static class KeywordMatch {
            private final String keyword;
            private final String nodeId;
            private final MatchType matchType;
        }

        @Data
        public static class Connection {
            private final String from;
            private final Ontology.EdgeType type;
            private final String to;
        }
    }
}
