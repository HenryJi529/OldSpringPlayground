package com.morningstar.old.demo.mcp.quest;

import lombok.Data;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "app.quest")
@Data
public class QuestProperties {
    private OntologyProperties ontology;
    private DataSourceProperties datasource = new DataSourceProperties();
    private int queryMaxRows;
    private int queryTimeoutMs;

    @Data
    public static class OntologyProperties {
        private List<Ontology.TableNode> tables = new ArrayList<>();
        private List<Ontology.ColumnNode> columns = new ArrayList<>();
        private List<Ontology.ConceptNode> concepts = new ArrayList<>();
        private List<Ontology.PropertyNode> properties = new ArrayList<>();
        private List<Ontology.EnumNode> enums = new ArrayList<>();
        private List<Ontology.EdgeCfg> edges = new ArrayList<>();
    }
}
