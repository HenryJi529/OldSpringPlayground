package com.morningstar.old.demo.mcp.quest;

import com.morningstar.old.demo.mcp.QuestEndpoint;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.util.AopTestUtils;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties = "app.quest.query-timeout-ms=500")
class SqlExecuteTimeoutTest {

    @Autowired
    private QuestEndpoint questEndpoint;

    private QuestEndpoint questEndpoint() {
        return AopTestUtils.getTargetObject(questEndpoint);
    }

    @Test
    void timesOutLongRunningQuery() {
        assertThatThrownBy(() -> questEndpoint().executeSql(
                "SELECT SUM(a.id) AS s FROM transactions a CROSS JOIN transactions b"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("超时");
    }
}
