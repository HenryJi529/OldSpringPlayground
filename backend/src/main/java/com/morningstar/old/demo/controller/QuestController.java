package com.morningstar.old.demo.controller;

import com.morningstar.old.demo.mcp.QuestEndpoint;
import com.morningstar.old.demo.mcp.QuestEndpoint.EdgeType;
import com.morningstar.old.demo.mcp.QuestEndpoint.GraphEdge;
import com.morningstar.old.demo.mcp.QuestEndpoint.GraphNode;
import com.morningstar.old.demo.mcp.QuestEndpoint.NodeType;
import com.morningstar.old.infra.response.R;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.jgrapht.Graph;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.stream.Collectors;

/** 本体图查询接口：全图仅返回摘要，节点详细信息按需获取。 */
@Tag(name = "本体图相关接口定义")
@RestController
@RequestMapping("/demo/quest")
@RequiredArgsConstructor
public class QuestController {

    private final QuestEndpoint questEndpoint;

    @Operation(summary = "获取本体图摘要")
    @GetMapping("/graph")
    public R<GraphView> graph() {
        Graph<GraphNode, GraphEdge> graph = questEndpoint.getOntology().getGraph();
        List<NodeView> nodes = graph.vertexSet().stream()
                .map(node -> new NodeView(node.getId(), node.getType(), node.getName()))
                .collect(Collectors.toList());
        List<EdgeView> edges = graph.edgeSet().stream()
                .map(edge -> new EdgeView(
                        graph.getEdgeSource(edge).getId(),
                        graph.getEdgeTarget(edge).getId(),
                        edge.getType()))
                .collect(Collectors.toList());
        return R.ok(new GraphView(nodes, edges));
    }

    @Operation(summary = "获取节点详情")
    @GetMapping("/node")
    public R<GraphNode> node(@RequestParam("id") String id) {
        GraphNode node = questEndpoint.getOntology().getNodeById().get(id);
        if (node == null) {
            return R.error(HttpStatus.NOT_FOUND.name(), "节点不存在");
        }
        return R.ok(node);
    }

    @Data
    @AllArgsConstructor
    @Schema(description = "G6 图数据")
    public static class GraphView {
        private List<NodeView> nodes;
        private List<EdgeView> edges;
    }

    @Data
    @AllArgsConstructor
    @Schema(description = "图节点摘要")
    public static class NodeView {
        private String id;
        private NodeType type;
        private String name;
    }

    @Data
    @AllArgsConstructor
    @Schema(description = "图有向边")
    public static class EdgeView {
        private String source;
        private String target;
        private EdgeType type;
    }
}
