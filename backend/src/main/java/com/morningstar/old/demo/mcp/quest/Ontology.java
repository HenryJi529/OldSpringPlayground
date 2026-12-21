package com.morningstar.old.demo.mcp.quest;

import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.jgrapht.Graph;
import org.jgrapht.graph.AsUnmodifiableGraph;
import org.jgrapht.graph.DefaultEdge;
import org.jgrapht.graph.SimpleDirectedGraph;
import org.noear.solon.annotation.Param;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConstructorBinding;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 由 app.quest 配置创建的只读语义图，在 Spring 启动时自动组装。 */
@Slf4j
@Getter
@ToString
@Component
@EnableConfigurationProperties(Ontology.QuestProperties.class)
public class Ontology {

    @Getter(AccessLevel.NONE)
    @ToString.Exclude
    private final QuestProperties questProperties;

    private Set<TableNode> tables;
    private Set<ColumnNode> columns;
    private Set<ConceptNode> concepts;
    private Set<PropertyNode> properties;
    private Set<EnumNode> enums;

    private Map<String, GraphNode> nodeById;

    private Graph<GraphNode, GraphEdge> graph;

    public Ontology(QuestProperties questProperties) {
        this.questProperties = questProperties;
    }

    /** 将 Spring 绑定的配置组装成全局唯一、运行期只读的语义图对象。 */
    @PostConstruct
    public void create() {
        List<GraphNode> nodes = new ArrayList<>();
        nodes.addAll(questProperties.getTables());
        nodes.addAll(questProperties.getColumns());
        nodes.addAll(questProperties.getConcepts());
        nodes.addAll(questProperties.getProperties());
        nodes.addAll(questProperties.getEnums());

        Map<String, GraphNode> nodeById = new LinkedHashMap<>();
        for (GraphNode node : nodes) {
            GraphNode previous = nodeById.putIfAbsent(node.getId(), node);
            if (previous != null) {
                throw new IllegalStateException("Duplicate node id: " + node.getId());
            }
        }

        SimpleDirectedGraph<GraphNode, GraphEdge> graph =
                new SimpleDirectedGraph<>(GraphEdge.class);
        for (GraphNode node : nodes) {
            if (!graph.addVertex(node)) {
                throw new IllegalStateException("Duplicate graph vertex: " + node.getId());
            }
        }

        for (EdgeCfg edgeCfg : questProperties.getEdges()) {
            GraphNode from = nodeById.get(edgeCfg.getFrom());
            GraphNode to = nodeById.get(edgeCfg.getTo());
            if (from == null || to == null) {
                throw new IllegalStateException("Edge references missing node: "
                        + edgeCfg.getFrom() + " -> " + edgeCfg.getTo());
            }
            GraphEdge edge = new GraphEdge(edgeCfg.getType());
            if (!graph.addEdge(from, to, edge)) {
                throw new IllegalStateException("Duplicate or invalid edge: "
                        + edgeCfg.getFrom() + " -> " + edgeCfg.getTo()
                        + " [" + edgeCfg.getType() + "]");
            }
        }

        this.tables = Collections.unmodifiableSet(new LinkedHashSet<>(questProperties.getTables()));
        this.columns = Collections.unmodifiableSet(new LinkedHashSet<>(questProperties.getColumns()));
        this.concepts = Collections.unmodifiableSet(new LinkedHashSet<>(questProperties.getConcepts()));
        this.properties = Collections.unmodifiableSet(new LinkedHashSet<>(questProperties.getProperties()));
        this.enums = Collections.unmodifiableSet(new LinkedHashSet<>(questProperties.getEnums()));
        this.nodeById = Collections.unmodifiableMap(nodeById);
        this.graph = new AsUnmodifiableGraph<>(graph);
        log.info("Ontology initialized: {} nodes, {} edges",
                graph.vertexSet().size(), graph.edgeSet().size());
    }

    public enum NodeType {
        CONCEPT,
        PROPERTY,
        TABLE,
        COLUMN,
        ENUM
    }

    public enum EdgeType {
        HAS_PROPERTY,
        HAS_COLUMN,
        MAPS_TO,
        REALIZES,
        USE_ENUM,
        IS_A
    }

    @Getter
    @ToString
    public abstract static class GraphNode {
        private final String id;
        private final NodeType type;
        private final String name;
        private final String description;
        private final List<String> aliases;

        protected GraphNode(String id, NodeType type, String name, String description,
                            List<String> aliases) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.description = description;
            this.aliases = aliases == null ? Collections.emptyList() : aliases;
        }

        @Override
        public final boolean equals(Object o) {
            if (o instanceof GraphNode) {
                return ((GraphNode) o).id.equals(id);
            }
            return false;
        }

        @Override
        public final int hashCode() {
            return id.hashCode();
        }
    }

    @Getter
    @ToString(callSuper = true)
    public static class TableNode extends GraphNode {
        @Param(description = "该表的DDL，含列、主键、唯一键、外键，可用于判断连接列是否有索引")
        private final String definition;
        @Param(description = "该表的总记录数（量级，非实时），用于比较表规模、确定多表 JOIN 的驱动表")
        private final Integer rows;

        @ConstructorBinding
        public TableNode(String id, String name, String description, List<String> aliases,
                         String definition, Integer rows) {
            super(id, NodeType.TABLE, name, description, aliases);
            this.definition = definition;
            this.rows = rows;
        }
    }

    @Getter
    @ToString(callSuper = true)
    public static class ColumnNode extends GraphNode {
        @Param(description = "字段存储单位，如 元/月/份/百分数；无单位时为空串。用户提到“万元/亿元”等口径时需据此换算（如除以 10000）", required = false)
        private final String unit;

        @ConstructorBinding
        public ColumnNode(String id, String name, String description, List<String> aliases, String unit) {
            super(id, NodeType.COLUMN, name, description, aliases);
            this.unit = unit == null ? "" : unit;
        }
    }

    @Getter
    @ToString(callSuper = true)
    public static class ConceptNode extends GraphNode {
        @ConstructorBinding
        public ConceptNode(String id, String name, String description, List<String> aliases) {
            super(id, NodeType.CONCEPT, name, description, aliases);
        }
    }

    @Getter
    @ToString(callSuper = true)
    public static class PropertyNode extends GraphNode {
        @ConstructorBinding
        public PropertyNode(String id, String name, String description, List<String> aliases) {
            super(id, NodeType.PROPERTY, name, description, aliases);
        }
    }

    @Getter
    @ToString(callSuper = true)
    public static class EnumNode extends GraphNode {
        @Param(description = "码值 code 到中文含义的映射")
        private final Map<String, String> mappings;

        @ConstructorBinding
        public EnumNode(String id, String name, String description, List<String> aliases,
                        Map<String, String> mappings) {
            super(id, NodeType.ENUM, name, description, aliases);
            this.mappings = mappings;
        }
    }

    @Getter
    @ToString
    public static class GraphEdge extends DefaultEdge {
        private final EdgeType type;

        public GraphEdge(EdgeType type) {
            this.type = type;
        }
    }

    @Data
    public static class EdgeCfg {
        private String from;
        private String to;
        private EdgeType type;
    }

    /** 对应 application.yml 中 app.quest 段：节点配置由 Spring 直接绑定成图节点对象。 */
    @Data
    @ConfigurationProperties(prefix = "app.quest")
    public static class QuestProperties {
        private DataSourceProperties datasource = new DataSourceProperties();
        private List<TableNode> tables = new ArrayList<>();
        private List<ColumnNode> columns = new ArrayList<>();
        private List<ConceptNode> concepts = new ArrayList<>();
        private List<PropertyNode> properties = new ArrayList<>();
        private List<EnumNode> enums = new ArrayList<>();
        private List<EdgeCfg> edges = new ArrayList<>();
    }
}
