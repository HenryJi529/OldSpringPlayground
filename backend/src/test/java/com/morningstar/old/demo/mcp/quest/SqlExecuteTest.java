package com.morningstar.old.demo.mcp.quest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.morningstar.old.demo.mcp.QuestEndpoint;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.AopTestUtils;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
class SqlExecuteTest {

    @Autowired
    private QuestEndpoint questEndpoint;

    @Autowired
    private QuestProperties questProperties;

    @Autowired
    private ObjectMapper objectMapper;

    private QuestEndpoint questEndpoint() {
        return AopTestUtils.getTargetObject(questEndpoint);
    }

    private JsonNode printJson(QuestEndpoint.SqlQueryResult result) throws Exception {
        String json = objectMapper.writeValueAsString(result);
        System.out.println("查询结果 JSON：" + json);
        return objectMapper.readTree(json);
    }

    @Test
    void executeSingleValueSql() throws Exception {
        QuestEndpoint.SqlQueryResult result = questEndpoint().executeSql(
                "SELECT COUNT(*) AS customer_count FROM customers;"
        );

        JsonNode json = printJson(result);
        assertThat(result.getTypes())
                .extracting(QuestEndpoint.SqlColumn::getName)
                .containsExactly("customer_count");
        assertThat(result.getTypes().get(0).getType()).isEqualTo("BIGINT");
        assertThat(result.getRows()).hasSize(1);
        assertThat(result.getRows().get(0).keySet()).containsExactly("customer_count");
        assertThat(result.getRows().get(0).get("customer_count")).isInstanceOf(Number.class);

        assertThat(json.size()).isEqualTo(4);
        assertThat(json.has("types")).isTrue();
        assertThat(json.has("rows")).isTrue();
        assertThat(json.has("elapsedMs")).isTrue();
        assertThat(json.has("truncated")).isTrue();
        assertThat(json.has("columns")).isFalse();
        assertThat(json.has("rowCount")).isFalse();
        assertThat(result.isTruncated()).isFalse();
        assertThat(json.get("truncated").asBoolean()).isFalse();
        assertThat(json.get("rows").get(0).get("customer_count").isIntegralNumber()).isTrue();
    }

    @Test
    void executeCteSql() throws Exception {
        QuestEndpoint.SqlQueryResult result = questEndpoint().executeSql(
                "WITH selected AS (SELECT 1 AS id) SELECT id FROM selected"
        );

        JsonNode json = printJson(result);
        assertThat(result.getTypes())
                .extracting(QuestEndpoint.SqlColumn::getName)
                .containsExactly("id");
        assertThat(result.getRows()).hasSize(1);
        assertThat(result.getRows().get(0).get("id")).isInstanceOf(Number.class);
        assertThat(json.get("rows").get(0).get("id").isIntegralNumber()).isTrue();
    }

    @Test
    void executeMultipleRowsSql() throws Exception {
        QuestEndpoint.SqlQueryResult result = questEndpoint().executeSql(
                "SELECT status, COUNT(*) AS total FROM accounts GROUP BY status ORDER BY status"
        );

        JsonNode json = printJson(result);
        assertThat(result.getTypes())
                .extracting(QuestEndpoint.SqlColumn::getName)
                .containsExactly("status", "total");
        assertThat(result.getRows()).hasSizeGreaterThan(1);
        assertThat(result.getRows()).allSatisfy(row -> {
            assertThat(row.keySet()).containsExactly("status", "total");
            assertThat(row.get("status")).isInstanceOf(String.class);
            assertThat(row.get("total")).isInstanceOf(Number.class);
        });

        assertThat(json.get("rows").size()).isEqualTo(result.getRows().size());
        for (JsonNode row : json.get("rows")) {
            assertThat(row.size()).isEqualTo(2);
            assertThat(row.get("status").isTextual()).isTrue();
            assertThat(row.get("total").isIntegralNumber()).isTrue();
        }
    }

    @Test
    void rejectNonSelectAtEndpoint() {
        assertThatThrownBy(() -> questEndpoint().executeSql("SHOW TABLES"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("只读查询");
    }

    @Test
    void rejectMultipleStatementsAtEndpoint() {
        assertThatThrownBy(() -> questEndpoint().executeSql("SELECT 1; SELECT 2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("一条 SQL");
    }

    @Test
    void rejectDuplicateColumnNames() {
        assertThatThrownBy(() -> questEndpoint().executeSql(
                "SELECT NULL AS duplicate_value, 2 AS duplicate_value"
        ))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("duplicate_value")
                .hasMessageContaining("唯一别名");
    }

    @Test
    void returnTypesForEmptyResult() throws Exception {
        QuestEndpoint.SqlQueryResult result = questEndpoint().executeSql(
                "SELECT id FROM customers WHERE 1 = 0"
        );

        JsonNode json = printJson(result);
        assertThat(result.getTypes())
                .extracting(QuestEndpoint.SqlColumn::getName)
                .containsExactly("id");
        assertThat(result.getRows()).isEmpty();
        assertThat(json.get("types").size()).isEqualTo(1);
        assertThat(json.get("rows").isArray()).isTrue();
        assertThat(json.get("rows").size()).isZero();
    }

    @Test
    void preserveSqlNullAsJsonNull() throws Exception {
        QuestEndpoint.SqlQueryResult result = questEndpoint().executeSql(
                "SELECT CAST(NULL AS CHAR) AS nullable_value"
        );

        JsonNode json = printJson(result);
        assertThat(result.getRows()).hasSize(1);
        Map<String, Object> row = result.getRows().get(0);
        assertThat(row).containsKey("nullable_value");
        assertThat(row.get("nullable_value")).isNull();
        assertThat(json.get("rows").get(0).has("nullable_value")).isTrue();
        assertThat(json.get("rows").get(0).get("nullable_value").isNull()).isTrue();
    }

    @Test
    void truncatesRowsBeyondMaxRows() throws Exception {
        QuestEndpoint.SqlQueryResult result = questEndpoint().executeSql("SELECT * FROM accounts");

        assertThat(result.isTruncated()).isTrue();
        assertThat(result.getRows()).hasSize(questProperties.getQueryMaxRows());

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(result));
        assertThat(json.get("truncated").asBoolean()).isTrue();
        assertThat(json.get("rows").size()).isEqualTo(questProperties.getQueryMaxRows());
    }

    @Test
    void notTruncatedWhenResultWithinMaxRows() throws Exception {
        QuestEndpoint.SqlQueryResult result = questEndpoint().executeSql(
                "SELECT * FROM accounts WHERE 1 = 0");

        assertThat(result.isTruncated()).isFalse();
        assertThat(result.getRows()).isEmpty();

        JsonNode json = objectMapper.readTree(objectMapper.writeValueAsString(result));
        assertThat(json.get("truncated").asBoolean()).isFalse();
        assertThat(json.get("rows").size()).isZero();
    }
}
