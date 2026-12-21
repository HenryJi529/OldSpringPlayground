package com.morningstar.old.demo.controller;

import com.morningstar.old.demo.mcp.quest.Ontology;
import com.morningstar.old.demo.mcp.quest.Ontology.EdgeType;
import com.morningstar.old.demo.mcp.quest.Ontology.GraphEdge;
import com.morningstar.old.demo.mcp.quest.Ontology.GraphNode;
import com.morningstar.old.demo.mcp.quest.Ontology.NodeType;
import com.morningstar.old.demo.mcp.quest.OntologySearchResult;
import com.morningstar.old.demo.mcp.quest.OntologySearchService;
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

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** 本体图查询接口：全图仅返回摘要，节点详细信息按需获取。 */
@Tag(name = "本体图相关接口定义")
@RestController
@RequestMapping("/demo/quest")
@RequiredArgsConstructor
public class QuestController {

    private final Ontology ontology;

    private final OntologySearchService ontologySearchService;

    @Operation(summary = "获取本体图摘要")
    @GetMapping("/graph")
    public R<GraphView> graph() {
        Graph<GraphNode, GraphEdge> graph = ontology.getGraph();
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
        GraphNode node = ontology.getNodeById().get(id);
        if (node == null) {
            return R.error(HttpStatus.NOT_FOUND.name(), "节点不存在");
        }
        return R.ok(node);
    }

    @Operation(summary = "搜索本体子图，返回命中节点 ID")
    @GetMapping("/search")
    public R<SearchView> search(
            @RequestParam("keywords") String keywords,
            @RequestParam(value = "topK", defaultValue = "2") Integer topK) {
        List<String> keywordList = splitKeywords(keywords);
        if (keywordList.isEmpty()) {
            return R.error(HttpStatus.BAD_REQUEST.name(), "关键词不能为空");
        }
        if (topK == null || topK < 1 || topK > 4) {
            return R.error(HttpStatus.BAD_REQUEST.name(), "topK 取值范围 1～4");
        }

        OntologySearchResult result = ontologySearchService.search(keywordList, topK);

        Set<String> conceptIds = new LinkedHashSet<>();
        Set<String> propertyIds = new LinkedHashSet<>();
        Set<String> tableIds = new LinkedHashSet<>();
        Set<String> columnIds = new LinkedHashSet<>();
        Set<String> enumIds = new LinkedHashSet<>();

        for (OntologySearchResult.KeywordMatch match : result.getKeywordMatches()) {
            GraphNode node = ontology.getNodeById().get(match.getNodeId());
            if (node == null) {
                continue;
            }
            if (node.getType() == NodeType.CONCEPT) {
                conceptIds.add(node.getId());
            } else if (node.getType() == NodeType.PROPERTY) {
                propertyIds.add(node.getId());
            }
        }
        for (Ontology.TableNode table : result.getTables()) {
            tableIds.add(table.getId());
        }
        for (Ontology.ColumnNode column : result.getColumns()) {
            columnIds.add(column.getId());
        }
        for (Ontology.EnumNode enumNode : result.getEnums()) {
            enumIds.add(enumNode.getId());
        }

        return R.ok(new SearchView(conceptIds, propertyIds, tableIds, columnIds, enumIds,
                result.getUnmatchedKeywords()));
    }

    /** 按英文或中文逗号拆分并去空白；空串被过滤，仅当整体为空时由调用方报错。 */
    private static List<String> splitKeywords(String keywords) {
        if (keywords == null) {
            return Collections.emptyList();
        }
        return Arrays.stream(keywords.split("[,，]"))
                .map(String::trim)
                .filter(keyword -> !keyword.isEmpty())
                .collect(Collectors.toList());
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

    @Data
    @AllArgsConstructor
    @Schema(description = "本体搜索命中的节点 ID 集合")
    public static class SearchView {
        private Set<String> conceptIds;
        private Set<String> propertyIds;
        private Set<String> tableIds;
        private Set<String> columnIds;
        private Set<String> enumIds;
        private List<String> unmatchedKeywords;
    }
}
