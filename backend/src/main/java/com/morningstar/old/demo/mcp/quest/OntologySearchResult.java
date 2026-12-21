package com.morningstar.old.demo.mcp.quest;

import lombok.Data;

import java.util.List;
import java.util.Set;

/** search_ontology 的领域结果：命中的概念/属性、未命中关键词、概念细化建议及物理子图表/列/码值/连接。 */
@Data
public class OntologySearchResult {
    private final List<KeywordMatch> keywordMatches;
    private final List<String> unmatchedKeywords;
    private final List<ConceptRefinement> conceptRefinements;
    private final Set<Ontology.TableNode> tables;
    private final Set<Ontology.ColumnNode> columns;
    private final Set<Ontology.EnumNode> enums;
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
