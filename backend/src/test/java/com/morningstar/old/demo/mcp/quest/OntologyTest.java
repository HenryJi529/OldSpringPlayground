package com.morningstar.old.demo.mcp.quest;

import com.morningstar.old.demo.mcp.quest.Ontology.ConceptNode;
import com.morningstar.old.demo.mcp.quest.Ontology.ColumnNode;
import com.morningstar.old.demo.mcp.quest.Ontology.EdgeCfg;
import com.morningstar.old.demo.mcp.quest.Ontology.EdgeType;
import com.morningstar.old.demo.mcp.quest.Ontology.EnumNode;
import com.morningstar.old.demo.mcp.quest.Ontology.GraphEdge;
import com.morningstar.old.demo.mcp.quest.Ontology.GraphNode;
import com.morningstar.old.demo.mcp.quest.Ontology.NodeType;
import com.morningstar.old.demo.mcp.quest.Ontology.PropertyNode;
import com.morningstar.old.demo.mcp.quest.Ontology.TableNode;
import org.jgrapht.Graph;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class OntologyTest {

    private static final Set<String> NON_QUERYABLE_COLUMNS = new HashSet<>(Arrays.asList(
            "column:cards.cvv", "column:cards.pin_hash"));

    private static final Map<String, String> ACCOUNT_ROLE_PROPERTIES = new HashMap<>();

    private static final Set<String> ABSTRACT_CONCEPTS = new HashSet<>(Arrays.asList(
            "concept:transaction_record", "concept:channel_transaction", "concept:address",
            "concept:recurring_fund_arrangement", "concept:credit_arrangement", "concept:transaction_device"));

    private static final Map<String, String> CONCEPT_PARENTS = new HashMap<>();

    static {
        ACCOUNT_ROLE_PROPERTIES.put("column:transfers.source_account_id", "property:transfer_source_account_id");
        ACCOUNT_ROLE_PROPERTIES.put("column:transfers.destination_account_id", "property:transfer_destination_account_id");
        ACCOUNT_ROLE_PROPERTIES.put("column:standing_orders.source_account_id", "property:standing_order_source_account_id");
        ACCOUNT_ROLE_PROPERTIES.put("column:standing_orders.destination_account_id", "property:standing_order_destination_account_id");
        ACCOUNT_ROLE_PROPERTIES.put("column:overdraft_protections.account_id", "property:overdraft_protected_account_id");
        ACCOUNT_ROLE_PROPERTIES.put("column:overdraft_protections.linked_account_id", "property:overdraft_linked_account_id");

        CONCEPT_PARENTS.put("concept:account_transaction", "concept:transaction_record");
        CONCEPT_PARENTS.put("concept:transfer", "concept:transaction_record");
        CONCEPT_PARENTS.put("concept:bill_payment", "concept:transaction_record");
        CONCEPT_PARENTS.put("concept:loan_payment", "concept:transaction_record");
        CONCEPT_PARENTS.put("concept:channel_transaction", "concept:transaction_record");
        CONCEPT_PARENTS.put("concept:atm_transaction", "concept:channel_transaction");
        CONCEPT_PARENTS.put("concept:pos_transaction", "concept:channel_transaction");
        CONCEPT_PARENTS.put("concept:customer_address", "concept:address");
        CONCEPT_PARENTS.put("concept:branch_address", "concept:address");
        CONCEPT_PARENTS.put("concept:direct_deposit", "concept:recurring_fund_arrangement");
        CONCEPT_PARENTS.put("concept:standing_order", "concept:recurring_fund_arrangement");
        CONCEPT_PARENTS.put("concept:credit_line", "concept:credit_arrangement");
        CONCEPT_PARENTS.put("concept:loan", "concept:credit_arrangement");
        CONCEPT_PARENTS.put("concept:atm_machine", "concept:transaction_device");
        CONCEPT_PARENTS.put("concept:pos_terminal", "concept:transaction_device");
    }

    @Autowired
    private QuestProperties questProperties;

    @Autowired
    private Ontology ontology;

    /**
     * 校验 Spring 启动时创建的全局 Ontology：分类集合、ID 索引和图共享同一批配置节点实例。
     * 分类集合、ID 索引与图结构不可修改，避免运行期破坏全局语义模型。
     */
    @Test
    void validateOntologyAssembly() {
        List<GraphNode> configuredNodes = new ArrayList<>();
        configuredNodes.addAll(questProperties.getOntology().getTables());
        configuredNodes.addAll(questProperties.getOntology().getColumns());
        configuredNodes.addAll(questProperties.getOntology().getConcepts());
        configuredNodes.addAll(questProperties.getOntology().getProperties());
        configuredNodes.addAll(questProperties.getOntology().getEnums());

        assertThat(ontology.getTables()).containsExactlyInAnyOrderElementsOf(questProperties.getOntology().getTables());
        assertThat(ontology.getColumns()).containsExactlyInAnyOrderElementsOf(questProperties.getOntology().getColumns());
        assertThat(ontology.getConcepts()).containsExactlyInAnyOrderElementsOf(questProperties.getOntology().getConcepts());
        assertThat(ontology.getProperties()).containsExactlyInAnyOrderElementsOf(questProperties.getOntology().getProperties());
        assertThat(ontology.getEnums()).containsExactlyInAnyOrderElementsOf(questProperties.getOntology().getEnums());
        assertThat(ontology.getNodeById()).hasSize(configuredNodes.size());
        Map<String, GraphNode> graphNodeById = ontology.getGraph().vertexSet().stream()
                .collect(Collectors.toMap(GraphNode::getId, Function.identity()));
        assertThat(configuredNodes).allSatisfy(node -> {
            assertThat(ontology.getNodeById().get(node.getId())).isSameAs(node);
            assertThat(graphNodeById.get(node.getId())).isSameAs(node);
        });
        assertThat(ontology.getGraph().vertexSet()).hasSize(configuredNodes.size())
                .containsExactlyInAnyOrderElementsOf(ontology.getNodeById().values());
        assertThat(ontology.getGraph().edgeSet()).hasSize(questProperties.getOntology().getEdges().size());

        assertThatThrownBy(() -> ontology.getTables().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ontology.getColumns().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ontology.getConcepts().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ontology.getProperties().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ontology.getEnums().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ontology.getNodeById().clear())
                .isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> ontology.getGraph().addVertex(
                new ConceptNode("concept:invalid", "非法节点", "测试只读约束", null)))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    /**
     * 校验与具体数据集无关的通用图约束。未来配置迁移到数据库并支持在线修改后，这些规则仍应成立。
     * 不断言 bank 的固定节点数量、具体身份组或业务字段。
     */
    @Test
    void validateGenericGraphContract() {
        Graph<GraphNode, GraphEdge> graph = ontology.getGraph();

        List<GraphNode> configuredNodes = new ArrayList<>();
        configuredNodes.addAll(questProperties.getOntology().getTables());
        configuredNodes.addAll(questProperties.getOntology().getColumns());
        configuredNodes.addAll(questProperties.getOntology().getConcepts());
        configuredNodes.addAll(questProperties.getOntology().getProperties());
        configuredNodes.addAll(questProperties.getOntology().getEnums());
        assertThat(configuredNodes).extracting(GraphNode::getId).doesNotHaveDuplicates();
        // SimpleDirectedGraph 不允许同一对端点之间存在平行边，即使 EdgeType 不同。
        assertThat(questProperties.getOntology().getEdges())
                .extracting(edge -> edge.getFrom() + "->" + edge.getTo())
                .doesNotHaveDuplicates();
        assertThat(graph.edgeSet()).allSatisfy(edge -> {
            assertThat(edge.getType()).isNotNull();
            switch (edge.getType()) {
                case HAS_COLUMN:
                    assertEdgeTypes(graph, edge, NodeType.TABLE, NodeType.COLUMN);
                    break;
                case USE_ENUM:
                    assertEdgeTypes(graph, edge, NodeType.COLUMN, NodeType.ENUM);
                    break;
                case HAS_PROPERTY:
                    assertEdgeTypes(graph, edge, NodeType.CONCEPT, NodeType.PROPERTY);
                    break;
                case REALIZES:
                    assertEdgeTypes(graph, edge, NodeType.TABLE, NodeType.CONCEPT);
                    break;
                case IS_A:
                    assertEdgeTypes(graph, edge, NodeType.CONCEPT, NodeType.CONCEPT);
                    break;
                case MAPS_TO:
                    assertEdgeTypes(graph, edge, NodeType.COLUMN, NodeType.PROPERTY);
                    break;
                default:
                    throw new AssertionError("未声明端点约束的边类型: " + edge.getType());
            }
        });

        for (ColumnNode column : ontology.getColumns()) {
            Set<GraphEdge> ownership = graphIncoming(graph, column, EdgeType.HAS_COLUMN);
            assertThat(ownership).hasSize(1);
            assertThat(graphOutgoing(graph, column, EdgeType.USE_ENUM)).hasSizeLessThanOrEqualTo(1);
            String columnId = column.getId();
            int separator = columnId.lastIndexOf('.');
            assertThat(columnId).matches("column:[a-z][a-z0-9_]*\\.[a-z][a-z0-9_]*");
            String expectedTableId = "table:" + columnId.substring("column:".length(), separator);
            assertThat(graph.getEdgeSource(ownership.iterator().next()).getId()).isEqualTo(expectedTableId);
        }
        for (TableNode table : ontology.getTables()) {
            assertThat(graphOutgoing(graph, table, EdgeType.REALIZES)).hasSize(1);
        }
        for (PropertyNode property : ontology.getProperties()) {
            assertThat(graphIncoming(graph, property, EdgeType.MAPS_TO)).isNotEmpty();
            assertThat(graphIncoming(graph, property, EdgeType.HAS_PROPERTY)).isNotEmpty();
        }

        for (ConceptNode concept : ontology.getConcepts()) {
            Set<GraphEdge> realizedBy = graphIncoming(graph, concept, EdgeType.REALIZES);
            Set<GraphEdge> children = graphIncoming(graph, concept, EdgeType.IS_A);
            assertThat(graphOutgoing(graph, concept, EdgeType.IS_A)).hasSizeLessThanOrEqualTo(1);
            if (children.isEmpty()) {
                assertThat(realizedBy).hasSize(1);
                GraphNode table = graph.getEdgeSource(realizedBy.iterator().next());
                Set<GraphNode> expectedProperties = new HashSet<>();
                for (GraphEdge hasColumn : graphOutgoing(graph, table, EdgeType.HAS_COLUMN)) {
                    GraphNode column = graph.getEdgeTarget(hasColumn);
                    for (GraphEdge mapsTo : graphOutgoing(graph, column, EdgeType.MAPS_TO)) {
                        expectedProperties.add(graph.getEdgeTarget(mapsTo));
                    }
                }
                Set<GraphNode> actualProperties = graphOutgoing(graph, concept, EdgeType.HAS_PROPERTY)
                        .stream().map(graph::getEdgeTarget).collect(Collectors.toSet());
                assertThat(actualProperties).isEqualTo(expectedProperties);
            } else {
                assertThat(realizedBy).isEmpty();
                assertThat(graphOutgoing(graph, concept, EdgeType.HAS_PROPERTY)).isEmpty();
            }
        }

        // 沿单父节点链向上走，重复访问即说明 IS_A 成环。
        for (ConceptNode concept : ontology.getConcepts()) {
            Set<GraphNode> visited = new HashSet<>();
            GraphNode current = concept;
            while (current != null) {
                assertThat(visited.add(current)).as("IS_A 不能成环：%s", current.getId()).isTrue();
                Set<GraphEdge> parents = graphOutgoing(graph, current, EdgeType.IS_A);
                current = parents.isEmpty() ? null : graph.getEdgeTarget(parents.iterator().next());
            }
        }
    }

    /**
     * 校验当前 bank 数据集的固定快照和业务语义契约：规模、中文名称、DDL、字段覆盖、码值、身份与角色、概念层级及描述。
     * 数据库结构或业务约定变化后，应修改配置和这里的期望值；通用图规则由 validateGenericGraphContract 负责。
     */
    @Test
    void validateBankDataset() {
        // 1. 配置规模：锁定当前快照的节点和边数量。
        assertThat(questProperties.getOntology().getTables()).hasSize(33);
        assertThat(questProperties.getOntology().getColumns()).hasSize(192);
        assertThat(questProperties.getOntology().getConcepts()).hasSize(39);
        assertThat(questProperties.getOntology().getProperties()).hasSize(141);
        assertThat(questProperties.getOntology().getEnums()).hasSize(24);
        assertThat(questProperties.getOntology().getEdges()).hasSize(654);

        // 2. 当前数据集的节点名称包含中文且不混入英文字母，并且每个节点都有说明。
        List<GraphNode> nodes = new ArrayList<>();
        nodes.addAll(questProperties.getOntology().getTables());
        nodes.addAll(questProperties.getOntology().getColumns());
        nodes.addAll(questProperties.getOntology().getConcepts());
        nodes.addAll(questProperties.getOntology().getProperties());
        nodes.addAll(questProperties.getOntology().getEnums());
        assertThat(nodes).allSatisfy(node -> {
            assertThat(node.getName()).isNotBlank()
                    .matches(".*[\\u4e00-\\u9fff].*")
                    .doesNotMatch(".*[A-Za-z].*");
            assertThat(node.getDescription()).isNotBlank();
        });

        // 建立 ID -> 节点索引，供后面按表 ID 查找 DDL。
        Map<String, GraphNode> nodeMap = nodes.stream()
                .collect(Collectors.toMap(GraphNode::getId, Function.identity()));
        assertThat(nodeMap).hasSize(429);

        // 3. 各类节点的格式：表还要有非空行数和重建定义，枚举至少要有一个码值。
        assertThat(questProperties.getOntology().getTables()).allSatisfy(table -> {
            String tableName = table.getId().substring("table:".length());
            assertThat(table.getId()).matches("table:[a-z][a-z0-9_]*");
            assertThat(table.getRows()).isNotNull().isGreaterThanOrEqualTo(0);
            assertThat(table.getDefinition())
                    .contains("CREATE TABLE " + tableName + " (", "元数据重建");
        });
        assertThat(questProperties.getOntology().getColumns()).allSatisfy(column ->
                assertThat(column.getId()).matches("column:[a-z][a-z0-9_]*\\.[a-z][a-z0-9_]*"));
        assertThat(questProperties.getOntology().getConcepts()).allSatisfy(concept ->
                assertThat(concept.getId()).matches("concept:[a-z][a-z0-9_]*"));
        assertThat(questProperties.getOntology().getProperties()).allSatisfy(property ->
                assertThat(property.getId()).matches("property:[a-z][a-z0-9_]*"));
        // 名称和别名共同作为问数召回入口，属性标签全局不重复。
        List<String> propertyLabels = new ArrayList<>();
        questProperties.getOntology().getProperties().forEach(property -> {
            propertyLabels.add(property.getName());
            if (property.getAliases() != null) {
                propertyLabels.addAll(property.getAliases());
            }
        });
        assertThat(propertyLabels).doesNotHaveDuplicates();
        assertThat(questProperties.getOntology().getProperties())
                .extracting(PropertyNode::getId)
                .doesNotContain("property:cards_cvv", "property:cards_pin_hash",
                        "property:kyc_document_number", "property:safe_deposit_box_number");
        assertThat(questProperties.getOntology().getProperties())
                .filteredOn(property -> property.getId().endsWith("_internal_id"))
                .hasSize(33)
                .allSatisfy(property -> assertThat(property.getName()).endsWith("内部标识"));
        assertThat(questProperties.getOntology().getEnums()).allSatisfy(enumNode -> {
            assertThat(enumNode.getId()).matches("enum:[a-z][a-z0-9_]*");
            assertThat(enumNode.getMappings()).isNotEmpty();
            assertThat(enumNode.getDescription()).contains("非完整业务全集");
        });

        // 4. 当前 bank 快照的边类型数量。
        assertThat(questProperties.getOntology().getEdges()).filteredOn(edge -> edge.getType() == EdgeType.HAS_COLUMN).hasSize(192);
        assertThat(questProperties.getOntology().getEdges()).filteredOn(edge -> edge.getType() == EdgeType.USE_ENUM).hasSize(25);
        assertThat(questProperties.getOntology().getEdges()).filteredOn(edge -> edge.getType() == EdgeType.HAS_PROPERTY).hasSize(193);
        assertThat(questProperties.getOntology().getEdges()).filteredOn(edge -> edge.getType() == EdgeType.REALIZES).hasSize(33);
        assertThat(questProperties.getOntology().getEdges()).filteredOn(edge -> edge.getType() == EdgeType.MAPS_TO).hasSize(196);
        assertThat(questProperties.getOntology().getEdges()).filteredOn(edge -> edge.getType() == EdgeType.IS_A).hasSize(15);

        // 5. 当前快照中，每个字段都出现在所属表的 DDL 中；映射数量符合安全字段和角色字段约定。
        for (ColumnNode column : questProperties.getOntology().getColumns()) {
            String physicalName = column.getId().substring("column:".length());
            String tableId = "table:" + physicalName.substring(0, physicalName.lastIndexOf('.'));
            String physicalColumn = physicalName.substring(physicalName.lastIndexOf('.') + 1);
            assertThat(((TableNode) nodeMap.get(tableId)).getDefinition())
                    .as("表 %s 的定义应包含字段 %s", tableId, physicalColumn)
                    .contains("\n  " + physicalColumn + " ");
            // 无查询语义的字段不映射属性；六个账户角色字段同时映射通用身份和角色，其余字段单映射。
            int expectedMappings = NON_QUERYABLE_COLUMNS.contains(column.getId()) ? 0
                    : ACCOUNT_ROLE_PROPERTIES.containsKey(column.getId()) ? 2 : 1;
            assertThat(questProperties.getOntology().getEdges()).filteredOn(edge -> edge.getType() == EdgeType.MAPS_TO)
                    .filteredOn(edge -> edge.getFrom().equals(column.getId()))
                    .hasSize(expectedMappings);
        }

        // 当前 bank 每张表的主键都映射到该表 Concept 对应的内部身份属性。
        questProperties.getOntology().getTables().forEach(table -> {
            String conceptId = onlyTarget(table.getId(), EdgeType.REALIZES);
            String tableName = table.getId().substring("table:".length());
            String internalPropertyId = "property:" + conceptId.substring("concept:".length()) + "_internal_id";
            assertThat(onlyTarget("column:" + tableName + ".id", EdgeType.MAPS_TO))
                    .isEqualTo(internalPropertyId);
        });

        // 6. USE_ENUM 的源字段必须与 bank 库实测的 25 个码值字段完全一致，不能多也不能少。
        Set<String> expectedEnumColumns = new HashSet<>(Arrays.asList(
                "column:accounts.status", "column:accounts.type",
                "column:atm_machines.status", "column:atm_transactions.transaction_type",
                "column:audit_logs.action", "column:cards.status", "column:cards.type",
                "column:credit_lines.status", "column:currency_rates.base_currency",
                "column:currency_rates.target_currency", "column:customer_support_tickets.status",
                "column:direct_deposits.active_status", "column:direct_deposits.frequency",
                "column:investment_assets.asset_type", "column:kyc_documents.document_type",
                "column:kyc_documents.verification_status", "column:loans.status",
                "column:merchant_accounts.merchant_category_code", "column:merchant_accounts.status",
                "column:pos_terminals.status", "column:safe_deposit_boxes.size",
                "column:safe_deposit_boxes.status", "column:standing_orders.frequency",
                "column:support_messages.sender_type", "column:transactions.type"));
        Set<String> actualEnumColumns = questProperties.getOntology().getEdges().stream()
                .filter(edge -> edge.getType() == EdgeType.USE_ENUM)
                .map(EdgeCfg::getFrom)
                .collect(Collectors.toSet());
        assertThat(actualEnumColumns).isEqualTo(expectedEnumColumns);
        // 基准币种和目标币种共享同一套枚举，且 enum:currency 只有这两个来源字段。
        assertThat(questProperties.getOntology().getEdges().stream()
                .filter(edge -> edge.getType() == EdgeType.USE_ENUM)
                .filter(edge -> edge.getTo().equals("enum:currency"))
                .map(EdgeCfg::getFrom)
                .collect(Collectors.toSet()))
                .containsExactlyInAnyOrder(
                        "column:currency_rates.base_currency", "column:currency_rates.target_currency");

        assertBankSemanticPropertyMappings();
        assertBankConceptHierarchy();
        assertBankSemanticDescriptions();
        assertBankSemanticGuidance();
        assertBankColumnUnits();
    }

    /**
     * 校验显式逻辑身份组、账户角色双映射，以及明确同义和必须保持独立的属性。
     * 身份组按业务含义维护，不从数据库物理外键自动推导。
     */
    private void assertBankSemanticPropertyMappings() {
        // 十三个多字段身份组是独立业务规约，不从 DDL 外键或当前生成结果反向推导。
        assertIdentityGroup("property:account_internal_id",
                "column:accounts.id", "column:bill_payments.account_id", "column:cards.account_id",
                "column:direct_deposits.account_id", "column:overdraft_protections.account_id",
                "column:overdraft_protections.linked_account_id", "column:standing_orders.source_account_id",
                "column:standing_orders.destination_account_id", "column:transactions.account_id",
                "column:transfers.source_account_id", "column:transfers.destination_account_id");
        assertIdentityGroup("property:atm_machine_internal_id",
                "column:atm_machines.id", "column:atm_transactions.atm_id");
        assertIdentityGroup("property:branch_internal_id",
                "column:branches.id", "column:accounts.branch_id", "column:atm_machines.branch_id",
                "column:branch_addresses.branch_id", "column:departments.branch_id", "column:employees.branch_id",
                "column:loans.branch_id", "column:safe_deposit_boxes.branch_id");
        assertIdentityGroup("property:card_internal_id",
                "column:cards.id", "column:atm_transactions.card_id", "column:pos_transactions.card_id");
        assertIdentityGroup("property:support_ticket_internal_id",
                "column:customer_support_tickets.id", "column:support_messages.ticket_id");
        assertIdentityGroup("property:customer_internal_id",
                "column:customers.id", "column:accounts.customer_id", "column:addresses.customer_id",
                "column:credit_lines.customer_id", "column:customer_support_tickets.customer_id",
                "column:investments.customer_id", "column:kyc_documents.customer_id",
                "column:loans.customer_id", "column:merchant_accounts.customer_id",
                "column:safe_deposit_leases.customer_id");
        assertIdentityGroup("property:department_internal_id",
                "column:departments.id", "column:employee_departments.department_id");
        assertIdentityGroup("property:employee_internal_id",
                "column:employees.id", "column:audit_logs.employee_id",
                "column:customer_support_tickets.employee_id", "column:employee_departments.employee_id");
        assertIdentityGroup("property:investment_internal_id",
                "column:investments.id", "column:investment_assets.investment_id");
        assertIdentityGroup("property:loan_internal_id",
                "column:loans.id", "column:loan_payments.loan_id", "column:mortgages.loan_id");
        assertIdentityGroup("property:merchant_account_internal_id",
                "column:merchant_accounts.id", "column:pos_terminals.merchant_account_id");
        assertIdentityGroup("property:pos_terminal_internal_id",
                "column:pos_terminals.id", "column:pos_transactions.terminal_id");
        assertIdentityGroup("property:safe_deposit_box_internal_id",
                "column:safe_deposit_boxes.id", "column:safe_deposit_leases.box_id");

        // 六个角色字段既属于账户逻辑身份组，又保留各自业务角色，避免来源和目标被当成同一筛选条件。
        ACCOUNT_ROLE_PROPERTIES.forEach((columnId, rolePropertyId) -> {
            assertThat(targets(columnId, EdgeType.MAPS_TO))
                    .containsExactlyInAnyOrder("property:account_internal_id", rolePropertyId);
            String physicalName = columnId.substring("column:".length());
            String tableId = "table:" + physicalName.substring(0, physicalName.lastIndexOf('.'));
            String conceptId = onlyTarget(tableId, EdgeType.REALIZES);
            assertThat(questProperties.getOntology().getEdges())
                    .filteredOn(edge -> edge.getType() == EdgeType.HAS_PROPERTY)
                    .filteredOn(edge -> edge.getTo().equals(rolePropertyId))
                    .extracting(EdgeCfg::getFrom)
                    .containsExactly(conceptId);
        });
        for (String table : Arrays.asList("transfers", "standing_orders", "overdraft_protections")) {
            String conceptId = onlyTarget("table:" + table, EdgeType.REALIZES);
            assertThat(questProperties.getOntology().getEdges())
                    .filteredOn(edge -> edge.getType() == EdgeType.HAS_PROPERTY)
                    .filteredOn(edge -> edge.getFrom().equals(conceptId))
                    .filteredOn(edge -> edge.getTo().equals("property:account_internal_id"))
                    .hasSize(1);
        }

        // 对外业务编号与记录内部标识使用不同属性，避免“账号”“卡号”等自然语言命中错误字段。
        Map<String, String> businessNumbers = new HashMap<>();
        businessNumbers.put("column:accounts.account_number", "property:bank_account_number");
        businessNumbers.put("column:cards.card_number", "property:bank_card_number");
        businessNumbers.put("column:loans.loan_number", "property:loan_contract_number");
        businessNumbers.put("column:safe_deposit_boxes.box_number", "property:safe_deposit_box_business_number");
        businessNumbers.put("column:kyc_documents.document_number", "property:kyc_identity_document_number");
        businessNumbers.put("column:branches.routing_number", "property:branch_routing_number");
        businessNumbers.put("column:pos_terminals.serial_number", "property:pos_terminal_serial_number");
        businessNumbers.forEach((columnId, propertyId) ->
                assertThat(onlyTarget(columnId, EdgeType.MAPS_TO)).isEqualTo(propertyId));

        // Column 与业务属性使用同一语义名称；角色列对齐角色属性，安全字段明确不参与问数。
        Map<String, PropertyNode> propertyById = questProperties.getOntology().getProperties().stream()
                .collect(Collectors.toMap(PropertyNode::getId, Function.identity()));
        for (ColumnNode column : questProperties.getOntology().getColumns()) {
            if (NON_QUERYABLE_COLUMNS.contains(column.getId())) {
                assertThat(column.getDescription()).contains("不参与业务查询语义建模");
                continue;
            }
            String semanticPropertyId = ACCOUNT_ROLE_PROPERTIES.containsKey(column.getId())
                    ? ACCOUNT_ROLE_PROPERTIES.get(column.getId())
                    : onlyTarget(column.getId(), EdgeType.MAPS_TO);
            assertThat(column.getName())
                    .as("字段 %s 的名称应与业务属性一致", column.getId())
                    .isEqualTo(propertyById.get(semanticPropertyId).getName());
            assertThat(column.getDescription())
                    .as("字段 %s 的描述应与业务属性一致，防止两处配置语义漂移", column.getId())
                    .isEqualTo(propertyById.get(semanticPropertyId).getDescription());
        }

        // 非身份字段也只共享明确同义的属性。
        assertThat(onlyTarget("column:addresses.city", EdgeType.MAPS_TO))
                .isEqualTo(onlyTarget("column:branch_addresses.city", EdgeType.MAPS_TO));
        assertThat(onlyTarget("column:customers.email", EdgeType.MAPS_TO))
                .isEqualTo(onlyTarget("column:employees.email", EdgeType.MAPS_TO));
        assertThat(onlyTarget("column:transactions.amount", EdgeType.MAPS_TO))
                .isEqualTo("property:transaction_amount");
        assertThat(onlyTarget("column:atm_transactions.amount", EdgeType.MAPS_TO))
                .isEqualTo("property:transaction_amount");
        assertThat(onlyTarget("column:pos_transactions.amount", EdgeType.MAPS_TO))
                .isEqualTo("property:transaction_amount");
        assertThat(onlyTarget("column:transactions.timestamp", EdgeType.MAPS_TO))
                .isEqualTo("property:transaction_time");

        // 名称或类型相似不代表业务含义相同，以下属性必须互相独立。
        assertThat(onlyTarget("column:credit_lines.interest_rate", EdgeType.MAPS_TO))
                .isNotEqualTo(onlyTarget("column:loans.interest_rate", EdgeType.MAPS_TO));
        assertThat(onlyTarget("column:accounts.balance", EdgeType.MAPS_TO))
                .isNotEqualTo(onlyTarget("column:credit_lines.balance", EdgeType.MAPS_TO));
        assertThat(onlyTarget("column:transfers.amount", EdgeType.MAPS_TO))
                .isNotEqualTo(onlyTarget("column:standing_orders.amount", EdgeType.MAPS_TO));
        assertThat(onlyTarget("column:transfers.amount", EdgeType.MAPS_TO))
                .isNotEqualTo(onlyTarget("column:transactions.amount", EdgeType.MAPS_TO));

        // 账户交易和转账是两个主概念，分别锚定自己的默认表。
        assertThat(onlyTarget("table:transactions", EdgeType.REALIZES))
                .isEqualTo("concept:account_transaction");
        assertThat(onlyTarget("table:transfers", EdgeType.REALIZES))
                .isEqualTo("concept:transfer");
    }

    /**
     * 校验当前 bank 的 Concept 分类快照：六个抽象父概念和精确的十五条父子关系。
     * IS_A 方向、父概念无 REALIZES/HAS_PROPERTY 及无环等通用规则由 validateGenericGraphContract 负责。
     */
    private void assertBankConceptHierarchy() {
        assertThat(CONCEPT_PARENTS).hasSize(15);
        assertThat(questProperties.getOntology().getConcepts())
                .extracting(GraphNode::getId)
                .containsAll(ABSTRACT_CONCEPTS);
        assertThat(ABSTRACT_CONCEPTS)
                .containsExactlyInAnyOrderElementsOf(new HashSet<>(CONCEPT_PARENTS.values()));
        CONCEPT_PARENTS.forEach((child, parent) ->
                assertThat(targets(child, EdgeType.IS_A)).containsExactly(parent));
    }

    /**
     * 校验语义描述不重复 MAPS_TO、USE_ENUM 已经表达的图结构事实。
     * 来源字段和码值分别通过图边及 EnumNode 获取，避免子图上下文重复膨胀。
     */
    private void assertBankSemanticDescriptions() {
        assertThat(questProperties.getOntology().getProperties()).allSatisfy(property ->
                assertThat(property.getDescription())
                        .endsWith("。")
                        .doesNotContain("来源字段：", "已观测取值", "不依赖物理外键"));
        assertThat(questProperties.getOntology().getColumns()).allSatisfy(column ->
                assertThat(column.getDescription()).doesNotContain("码值见关联枚举"));
    }

    /**
     * 抽查直接影响 NL2SQL 选字段的关键消歧和统计边界，不复制全部人工描述。
     */
    private void assertBankSemanticGuidance() {
        assertThat(propertyDescription("property:account_internal_id"))
                .contains("不是对外银行账号");
        assertThat(propertyDescription("property:transfer_source_account_id"))
                .contains("不是转账目标账户或对外银行账号");
        assertThat(propertyDescription("property:transfer_destination_account_id"))
                .contains("不是转账来源账户或对外银行账号");
        assertThat(propertyDescription("property:transaction_amount"))
                .contains("跨表汇总前必须确认", "重复记录");

        EnumNode accountStatus = questProperties.getOntology().getEnums().stream()
                .filter(enumNode -> enumNode.getId().equals("enum:account_status"))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing enum: account_status"));
        assertThat(accountStatus.getMappings()).containsEntry("open", "正常");
        assertThat(accountStatus.getDescription()).contains("非完整业务全集");
    }

    /**
     * 校验字段存储单位：24 个有量纲的列配置了真实存储单位，其余列单位为空串，且全部列单位非 null。
     * 单位属于物理层（列按什么口径存储），AI 据此换算——例如用户问“万元”时，对存“元”的列除以 10000。
     */
    private void assertBankColumnUnits() {
        Map<String, String> expectedUnits = new HashMap<>();
        Arrays.asList(
                "column:accounts.balance", "column:atm_machines.cash_balance",
                "column:atm_transactions.amount", "column:bill_payments.amount",
                "column:credit_lines.balance", "column:credit_lines.credit_limit",
                "column:direct_deposits.amount", "column:investment_assets.purchase_price",
                "column:loan_payments.amount", "column:loan_payments.interest_paid",
                "column:loan_payments.principal_paid", "column:loans.amount",
                "column:mortgages.down_payment", "column:mortgages.property_value",
                "column:overdraft_protections.protection_limit", "column:pos_transactions.amount",
                "column:safe_deposit_boxes.annual_fee", "column:standing_orders.amount",
                "column:transactions.amount", "column:transfers.amount")
                .forEach(column -> expectedUnits.put(column, "元"));
        expectedUnits.put("column:credit_lines.interest_rate", "百分数");
        expectedUnits.put("column:loans.interest_rate", "百分数");
        expectedUnits.put("column:investment_assets.quantity", "份");
        expectedUnits.put("column:loans.term_months", "月");
        assertThat(expectedUnits).hasSize(24);

        Map<String, ColumnNode> columnById = questProperties.getOntology().getColumns().stream()
                .collect(Collectors.toMap(ColumnNode::getId, Function.identity()));
        // 全部列单位非 null，且只使用四种合法单位（缺省为空串）。
        assertThat(questProperties.getOntology().getColumns()).allSatisfy(column -> {
            assertThat(column.getUnit()).isNotNull();
            assertThat(column.getUnit()).isIn("", "元", "月", "份", "百分数");
        });
        // 有单位的列恰好是这 24 个，取值正确；其余列均为空串。
        Set<String> actualUnitColumns = questProperties.getOntology().getColumns().stream()
                .filter(column -> !column.getUnit().isEmpty())
                .map(ColumnNode::getId)
                .collect(Collectors.toSet());
        assertThat(actualUnitColumns).containsExactlyInAnyOrderElementsOf(expectedUnits.keySet());
        expectedUnits.forEach((columnId, unit) ->
                assertThat(columnById.get(columnId).getUnit()).isEqualTo(unit));
    }

    /** 按 ID 读取属性描述，供少量高价值语义契约断言使用。 */
    private String propertyDescription(String propertyId) {
        return questProperties.getOntology().getProperties().stream()
                .filter(property -> property.getId().equals(propertyId))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing property: " + propertyId))
                .getDescription();
    }

    /** 获取指定节点在指定类型边上的全部目标，用于 MAPS_TO 等多值关系。 */
    private Set<String> targets(String sourceId, EdgeType type) {
        return questProperties.getOntology().getEdges().stream()
                .filter(edge -> edge.getType() == type)
                .filter(edge -> edge.getFrom().equals(sourceId))
                .map(EdgeCfg::getTo)
                .collect(Collectors.toSet());
    }

    /** 获取指定节点在指定类型边上的唯一目标，数量不唯一时立即失败。 */
    private String onlyTarget(String sourceId, EdgeType type) {
        List<String> targets = questProperties.getOntology().getEdges().stream()
                .filter(edge -> edge.getType() == type)
                .filter(edge -> edge.getFrom().equals(sourceId))
                .map(EdgeCfg::getTo)
                .collect(Collectors.toList());
        assertThat(targets).hasSize(1);
        return targets.get(0);
    }

    /** 校验一个显式逻辑身份组的完整字段清单。 */
    private void assertIdentityGroup(String propertyId, String... expectedColumns) {
        assertThat(sourcesMappingTo(propertyId)).containsExactlyInAnyOrder(expectedColumns);
    }

    /** 查找映射到指定属性的全部字段。 */
    private Set<String> sourcesMappingTo(String propertyId) {
        return questProperties.getOntology().getEdges().stream()
                .filter(edge -> edge.getType() == EdgeType.MAPS_TO)
                .filter(edge -> edge.getTo().equals(propertyId))
                .map(EdgeCfg::getFrom)
                .collect(Collectors.toSet());
    }

    private Set<GraphEdge> graphIncoming(Graph<GraphNode, GraphEdge> graph,
                                         GraphNode node, EdgeType type) {
        return graph.incomingEdgesOf(node).stream()
                .filter(edge -> edge.getType() == type)
                .collect(Collectors.toSet());
    }

    private Set<GraphEdge> graphOutgoing(Graph<GraphNode, GraphEdge> graph,
                                         GraphNode node, EdgeType type) {
        return graph.outgoingEdgesOf(node).stream()
                .filter(edge -> edge.getType() == type)
                .collect(Collectors.toSet());
    }

    private void assertEdgeTypes(Graph<GraphNode, GraphEdge> graph, GraphEdge edge,
                                 NodeType expectedSource, NodeType expectedTarget) {
        assertThat(graph.getEdgeSource(edge).getType()).isEqualTo(expectedSource);
        assertThat(graph.getEdgeTarget(edge).getType()).isEqualTo(expectedTarget);
    }
}
