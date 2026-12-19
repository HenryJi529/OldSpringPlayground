package com.morningstar.old.demo.mcp;

import lombok.*;
import lombok.extern.slf4j.Slf4j;
import org.jgrapht.Graph;
import org.jgrapht.graph.AsUnmodifiableGraph;
import org.jgrapht.graph.DefaultEdge;
import org.jgrapht.graph.SimpleDirectedGraph;
import org.noear.solon.ai.annotation.ToolMapping;
import org.noear.solon.ai.mcp.McpChannel;
import org.noear.solon.ai.mcp.server.IMcpServerEndpoint;
import org.noear.solon.ai.mcp.server.annotation.McpServerEndpoint;
import org.noear.solon.annotation.Param;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConstructorBinding;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@McpServerEndpoint(channel = McpChannel.STREAMABLE, name = "quest", mcpEndpoint = "/mcp/quest")
@Component
@EnableConfigurationProperties(QuestEndpoint.QuestProperties.class)
public class QuestEndpoint implements IMcpServerEndpoint {

    @Getter
    private final Ontology ontology;

    public QuestEndpoint(QuestProperties properties) {
        this.ontology = createOntology(properties);
        log.info("Ontology initialized: {} nodes, {} edges",
                ontology.getGraph().vertexSet().size(), ontology.getGraph().edgeSet().size());
    }

    @ToolMapping(name = "greeting", title = "你好哇", description = "向指定的人打招呼")
    public String greeting(@Param(name = "name", description = "对方的名字", required = false) String name) {
        String target = name == null || name.trim().isEmpty() ? "world" : name.trim();
        return "Hello, " + target + "!";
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
    @RequiredArgsConstructor(access = AccessLevel.PROTECTED)
    public abstract static class GraphNode {
        private final String id;
        private final NodeType type;
        private final String name;
        private final String description;
        private final List<String> aliases;

        @Override
        public final boolean equals(Object o) {
            if(o instanceof GraphNode) {
                return ((GraphNode)o).id.equals(id);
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
        private final String definition;
        private final Integer rows;
        @ConstructorBinding
        public TableNode(String id, String name, String description, List<String> aliases, String definition, Integer rows) {
            super(id, NodeType.TABLE, name, description, aliases);
            this.definition = definition;
            this.rows = rows;
        }
    }

    @Getter
    @ToString(callSuper = true)
    public static class ColumnNode extends GraphNode {
        @ConstructorBinding
        public ColumnNode(String id, String name, String description, List<String> aliases) {
            super(id, NodeType.COLUMN, name, description, aliases);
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
        private final String unit; // 属性的单位说明
        @ConstructorBinding
        public PropertyNode(String id, String name, String description, List<String> aliases, String unit) {
            super(id, NodeType.PROPERTY, name, description, aliases);
            this.unit = unit;
        }
    }

    @Getter
    @ToString(callSuper = true)
    public static class EnumNode extends GraphNode {
        private final Map<String, String> mappings;
        @ConstructorBinding
        public EnumNode(String id, String name, String description, List<String> aliases, Map<String, String> mappings) {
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

    @Getter
    @ToString
    @RequiredArgsConstructor
    public static final class Ontology {
        private final Set<TableNode> tables;
        private final Set<ColumnNode> columns;
        private final Set<ConceptNode> concepts;
        private final Set<PropertyNode> properties;
        private final Set<EnumNode> enums;

        private final Map<String, GraphNode> nodeById;

        private final Graph<GraphNode, GraphEdge> graph;
    }

    @Data
    public static class EdgeCfg {
        private String from;
        private String to;
        private EdgeType type;
    }

    /**
     * 对应 application.yml 中 app.quest 段：节点配置由 Spring 直接绑定成图节点对象
     */
    @Data
    @ConfigurationProperties(prefix = "app.quest")
    public static class QuestProperties {
        private List<TableNode> tables = new ArrayList<>();
        private List<ColumnNode> columns = new ArrayList<>();
        private List<ConceptNode> concepts = new ArrayList<>();
        private List<PropertyNode> properties = new ArrayList<>();
        private List<EnumNode> enums = new ArrayList<>();
        private List<EdgeCfg> edges = new ArrayList<>();
    }

    /** 将 Spring 绑定的配置组装成全局唯一、运行期只读的语义图对象。 */
    private static Ontology createOntology(QuestProperties properties) {
        List<GraphNode> nodes = new ArrayList<>();
        nodes.addAll(properties.getTables());
        nodes.addAll(properties.getColumns());
        nodes.addAll(properties.getConcepts());
        nodes.addAll(properties.getProperties());
        nodes.addAll(properties.getEnums());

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

        for (EdgeCfg edgeCfg : properties.getEdges()) {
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

        return new Ontology(
                Collections.unmodifiableSet(new LinkedHashSet<>(properties.getTables())),
                Collections.unmodifiableSet(new LinkedHashSet<>(properties.getColumns())),
                Collections.unmodifiableSet(new LinkedHashSet<>(properties.getConcepts())),
                Collections.unmodifiableSet(new LinkedHashSet<>(properties.getProperties())),
                Collections.unmodifiableSet(new LinkedHashSet<>(properties.getEnums())),
                Collections.unmodifiableMap(nodeById),
                new AsUnmodifiableGraph<>(graph));
    }
}
