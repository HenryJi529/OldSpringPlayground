package com.morningstar.old.demo.mcp.quest;

import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReadOnlySqlValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT 1",
            "SELECT 1;;",
            "  select 1 AS value;  ",
            "/* leading; comment */ SELECT ';' AS delimiter; -- trailing; comment",
            "SELECT 'DELETE FROM customers; FOR UPDATE' AS text",
            "WITH selected AS (SELECT 1 AS id) SELECT id FROM selected",
            "WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 3) SELECT n FROM seq",
            "SELECT 1 AS id UNION ALL SELECT 2 AS id",
            "SELECT snapshot.id FROM (SELECT id FROM customers) AS snapshot WHERE snapshot.id IN (SELECT id FROM customers)"
    })
    void acceptSingleSelect(String sql) {
        assertThatCode(() -> ReadOnlySqlValidator.validate(sql)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\n\t", "-- comment only", "/* comment only */"})
    void rejectEmptyInput(String sql) {
        assertThatThrownBy(() -> ReadOnlySqlValidator.validate(sql))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT FROM",
            "SELECT 1 )"
    })
    void rejectInvalidSyntax(String sql) {
        assertThatThrownBy(() -> ReadOnlySqlValidator.validate(sql))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("语法不合法");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT 1; SELECT 2",
            "SELECT 1; /* separator */ SELECT 2",
            "SELECT 1; DELETE FROM customers",
            "SELECT 1; not sql"
    })
    void rejectMultipleStatements(String sql) {
        assertThatThrownBy(() -> ReadOnlySqlValidator.validate(sql))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("一条 SQL");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "INSERT INTO customers (id) VALUES (1)",
            "UPDATE customers SET id = 1",
            "DELETE FROM customers",
            "CREATE TABLE copied_customers (id INT)",
            "ALTER TABLE customers ADD COLUMN extra INT",
            "DROP TABLE customers",
            "TRUNCATE TABLE customers",
            "SHOW TABLES",
            "EXPLAIN SELECT 1",
            "CALL customer_procedure()",
            "SET @value = 1",
            "WITH selected AS (SELECT id FROM customers) UPDATE customers SET id = 1",
            "VALUES (1)"
    })
    void rejectNonSelectStatements(String sql) {
        assertThatThrownBy(() -> ReadOnlySqlValidator.validate(sql))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("只读查询");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT id INTO copied_customers FROM customers",
            "WITH copied AS (SELECT id INTO copied_customers FROM customers) SELECT * FROM copied",
            "SELECT id FROM customers UNION SELECT id INTO copied_customers FROM accounts",
            "SELECT * FROM (SELECT id INTO copied_customers FROM customers) AS copied",
            "SELECT id FROM customers WHERE id IN (SELECT id INTO copied_customers FROM accounts)",
            "SELECT c.id FROM customers c JOIN accounts a ON a.customer_id = c.id AND a.id IN (SELECT id INTO copied_customers FROM accounts)",
            "SELECT status FROM accounts GROUP BY (SELECT id INTO copied_customers FROM customers)",
            "SELECT id FROM customers ORDER BY (SELECT id INTO copied_customers FROM accounts)"
    })
    void rejectSelectIntoAtEveryDepth(String sql) {
        assertParsedButRejectedByPolicy(sql, "INTO");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT id FROM customers FOR UPDATE",
            "SELECT id FROM customers FOR UPDATE NOWAIT",
            "SELECT id FROM customers FOR UPDATE SKIP LOCKED",
            "SELECT id FROM customers WHERE id IN (SELECT id FROM accounts FOR UPDATE)"
    })
    void rejectRowLocksAtEveryDepth(String sql) {
        assertParsedButRejectedByPolicy(sql, "行锁");
    }

    private void assertParsedButRejectedByPolicy(String sql, String messagePart) {
        assertThatCode(() -> CCJSqlParserUtil.parseStatements(sql))
                .as("测试必须真正经过 AST 策略校验，而不是解析失败")
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> ReadOnlySqlValidator.validate(sql))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(messagePart);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "SELECT id INTO OUTFILE 'unused.txt' FROM customers",
            "SELECT id INTO DUMPFILE 'unused.txt' FROM customers",
            "SELECT id INTO @customer_id FROM customers",
            "SELECT id FROM customers LOCK IN SHARE MODE",
            "SELECT id FROM customers FOR SHARE"
    })
    void rejectMysqlFileAndSharedLockVariants(String sql) {
        assertThatThrownBy(() -> ReadOnlySqlValidator.validate(sql))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void doNotIncludeOriginalSqlInSyntaxErrorMessage() {
        String sql = "SELECT 'private-value' FROM";

        assertThatThrownBy(() -> ReadOnlySqlValidator.validate(sql))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageNotContaining(sql)
                .hasMessageNotContaining("private-value");
    }
}
