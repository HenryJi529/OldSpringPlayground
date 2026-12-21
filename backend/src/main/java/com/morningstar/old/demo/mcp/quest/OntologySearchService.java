package com.morningstar.old.demo.mcp.quest;

import com.morningstar.old.infra.util.StringSimilarityUtil;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.jgrapht.Graph;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 本体子图搜索：按业务关键词匹配 Concept/Property，展开物理子图（Table/Column 及
 * HAS_COLUMN、MAPS_TO 关系）并给出概念细化建议。纯领域逻辑，无 Solon/Spring 依赖，
 * MCP 的 QuestEndpoint.searchOntology 与 HTTP 的 /demo/quest/search 都汇聚到这里。
 */
@Component
@RequiredArgsConstructor
public class OntologySearchService {

    private static final double MIN_FUZZY_CONFIDENCE = 0.5;

    private final Ontology ontology;

    public OntologySearchResult search(List<String> keywords, Integer topK) {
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
                physicalSubgraph.getEnums(),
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
                .filter(node -> node.getAliases().stream().anyMatch(keyword::equals))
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
            candidate.getAliases().stream().filter(Objects::nonNull).forEach(texts::add);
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

        Set<Ontology.EnumNode> selectedEnums = new LinkedHashSet<>();
        for (Ontology.ColumnNode column : selectedColumns) {
            for (Ontology.GraphEdge usage : graph.outgoingEdgesOf(column)) {
                if (usage.getType() == Ontology.EdgeType.USE_ENUM) {
                    selectedEnums.add((Ontology.EnumNode) graph.getEdgeTarget(usage));
                }
            }
        }

        return new PhysicalSubgraph(selectedTables, selectedColumns, selectedEnums,
                buildConnections(selectedTables, selectedColumns, selectedEnums));
    }

    private List<OntologySearchResult.Connection> buildConnections(
            Set<Ontology.TableNode> tables, Set<Ontology.ColumnNode> columns,
            Set<Ontology.EnumNode> enums) {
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
        for (Ontology.ColumnNode column : columns) {
            for (Ontology.EnumNode enumNode : enums) {
                Ontology.GraphEdge edge = graph.getEdge(column, enumNode);
                if (edge != null && edge.getType() == Ontology.EdgeType.USE_ENUM) {
                    connections.add(new OntologySearchResult.Connection(
                            column.getId(), Ontology.EdgeType.USE_ENUM, enumNode.getId()));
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

    @Data
    private static class PhysicalSubgraph {
        private final Set<Ontology.TableNode> tables;
        private final Set<Ontology.ColumnNode> columns;
        private final Set<Ontology.EnumNode> enums;
        private final List<OntologySearchResult.Connection> connections;
    }
}
