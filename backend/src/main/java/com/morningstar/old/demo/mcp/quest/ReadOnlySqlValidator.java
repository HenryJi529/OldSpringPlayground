package com.morningstar.old.demo.mcp.quest;

import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.Statements;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.Select;
import net.sf.jsqlparser.statement.select.SelectBody;
import net.sf.jsqlparser.statement.select.SetOperationList;
import net.sf.jsqlparser.statement.select.WithItem;
import net.sf.jsqlparser.statement.values.ValuesStatement;
import net.sf.jsqlparser.util.deparser.ExpressionDeParser;
import net.sf.jsqlparser.util.deparser.SelectDeParser;
import org.jspecify.annotations.NonNull;

import java.util.List;

/**
 * execute_sql 的执行前校验器：在 JDBC 获取连接之前，只放行一条符合只读约定的查询。
 * 输入始终保持原样，校验通过后的 SQL 由调用方执行。
 *
 * <p>校验顺序：</p>
 * <ol>
 *     <li>拒绝 null、空白和没有语句的输入。</li>
 *     <li>使用 parseStatements 解析完整输入；字符串和注释中的分号不算语句分隔符，
 *     语法错误统一转换为不向调用方回显原始 SQL 的 IllegalArgumentException。</li>
 *     <li>要求解析结果恰好包含一个 Statement，且根语句是 Select。集合查询仍属于
 *     同一个 Statement，而 SELECT 1; SELECT 2 是两条语句。</li>
 *     <li>主查询体只接受 PlainSelect（普通 SELECT）和 SetOperationList
 *     （UNION 等集合查询），不把 VALUES 等其他可返回行的结构混入口径。</li>
 *     <li>遍历 CTE、主查询、UNION 分支及 FROM/WHERE/JOIN 等位置的所有嵌套子查询，
 *     对每个 PlainSelect 检查写目标和行锁，而不是只检查最外层。</li>
 * </ol>
 *
 * <p>除普通查询外，SELECT ... INTO 可能表示变量赋值、写入服务器文件，或在其他
 * 数据库方言中创建并写入表；FOR UPDATE、FOR SHARE 等虽然不修改行，却会加锁并可能
 * 阻塞其他事务。因此这些形式都不属于本工具的简单只读查询。NOWAIT、SKIP LOCKED、
 * WAIT 等附加属性也一并防御性检查。</p>
 *
 * <p>ReadOnlySelectVisitor 继承 SelectDeParser，只是为了复用其对完整 SELECT AST
 * 的遍历路径；ExpressionDeParser 负责进入表达式，遇到子查询时再回到该 visitor。
 * StringBuilder 仅是父类要求的遍历缓冲区，生成内容不会读取、返回或交给 JDBC。
 * CTE 挂在 Select.withItemsList 上，主查询则位于 Select.selectBody，二者分别访问。</p>
 *
 * <p>这里检查的是语法和语句形态，不验证表列是否存在，也不能替代 MySQL 方言校验、
 * 数据库只读账号、查询超时和资源限制。</p>
 */
public final class ReadOnlySqlValidator {

    private ReadOnlySqlValidator() {
    }

    public static void validate(String sql) {
        if (sql == null || sql.trim().isEmpty()) {
            throw new IllegalArgumentException("SQL 不能为空");
        }

        Statements statements;
        try {
            statements = CCJSqlParserUtil.parseStatements(sql);
        } catch (JSQLParserException e) {
            throw new IllegalArgumentException("SQL 语法不合法，请输入一条有效的只读查询", e);
        }

        Select select = getSelect(statements);
        SelectBody selectBody = select.getSelectBody();
        if (!(selectBody instanceof PlainSelect) && !(selectBody instanceof SetOperationList)) {
            throw new IllegalArgumentException("仅支持只读查询");
        }

        StringBuilder buffer = new StringBuilder();
        ReadOnlySelectVisitor visitor = new ReadOnlySelectVisitor(buffer);
        visitor.setExpressionVisitor(new ExpressionDeParser(visitor, buffer));
        if (select.getWithItemsList() != null) {
            for (WithItem withItem : select.getWithItemsList()) {
                withItem.accept(visitor);
            }
        }
        selectBody.accept(visitor);
    }

    private static @NonNull Select getSelect(Statements statements) {
        List<Statement> parsedStatements = statements.getStatements();
        if (parsedStatements == null || parsedStatements.isEmpty()) {
            throw new IllegalArgumentException("SQL 不能为空");
        }
        if (parsedStatements.size() != 1) {
            throw new IllegalArgumentException("只允许执行一条 SQL 查询");
        }

        Statement statement = parsedStatements.get(0);
        if (!(statement instanceof Select)) {
            throw new IllegalArgumentException("仅支持一条只读查询");
        }

        Select select = (Select) statement;
        return select;
    }

    /** 复用 deparser 的完整 AST 访问路径，不执行 SQL，也不使用生成的文本。 */
    private static class ReadOnlySelectVisitor extends SelectDeParser {

        private ReadOnlySelectVisitor(StringBuilder buffer) {
            super(buffer);
        }

        @Override
        public void visit(PlainSelect plainSelect) {
            if (plainSelect.getIntoTables() != null && !plainSelect.getIntoTables().isEmpty()) {
                throw new IllegalArgumentException("只读查询不允许 SELECT ... INTO");
            }
            if (plainSelect.isForUpdate() || plainSelect.isNoWait() || plainSelect.isSkipLocked()
                    || plainSelect.getWait() != null || plainSelect.getForUpdateTable() != null) {
                throw new IllegalArgumentException("只读查询不允许 FOR UPDATE、NOWAIT 或 SKIP LOCKED 行锁");
            }
            super.visit(plainSelect);
        }

        @Override
        public void visit(ValuesStatement valuesStatement) {
            throw new IllegalArgumentException("仅支持只读查询");
        }
    }
}
