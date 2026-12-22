# Bank 自然语言问数：十三道题与参考答案

以下结果于 **2026-12-20** 对当前 bank 数据集实际执行只读查询获得：第 1～10 题通过 Quest MCP 的 `execute_sql`，第 11～13 题通过 bank MySQL MCP 的只读查询。数据变化后需要重新执行 SQL 并更新结果。金额单位与源数据保持一致，不额外假定币种。

## 1. 账户总数与状态分布

**自然语言问题**

统计当前账户总数，并按账户状态分别列出数量。

**答案**

当前共有 **20,000 个账户**：正常（`open`）18,342 个、冻结（`frozen`）217 个、关闭（`closed`）1,441 个。

**推荐 SQL**

```sql
SELECT status, COUNT(*) AS account_count
FROM accounts
GROUP BY status
ORDER BY status
```

**实际结果**

| status | account_count |
|---|---:|
| closed | 1,441 |
| frozen | 217 |
| open | 18,342 |

## 2. 正常账户数量与余额

**自然语言问题**

状态正常的账户共有多少个，余额合计是多少？

**答案**

正常账户共有 **18,342 个**，余额合计为 **490,525,789.08**。

**推荐 SQL**

```sql
SELECT COUNT(*) AS open_account_count,
       COALESCE(SUM(balance), 0) AS total_balance
FROM accounts
WHERE status = 'open'
```

**实际结果**

| open_account_count | total_balance |
|---:|---:|
| 18,342 | 490,525,789.08 |

## 3. 按账户类型统计正常账户

**自然语言问题**

各类正常账户分别有多少个，余额合计分别是多少？

**答案**

正常账户中，`checking` 数量最多，共 10,925 个；其次是 `savings` 5,894 个和 `business` 1,523 个。三类账户数量合计 18,342 个，余额合计 490,525,789.08，与第 2 题一致。

**推荐 SQL**

```sql
SELECT type AS account_type,
       COUNT(*) AS account_count,
       SUM(balance) AS total_balance
FROM accounts
WHERE status = 'open'
GROUP BY type
ORDER BY account_count DESC, type
```

**实际结果**

| account_type | account_count | total_balance |
|---|---:|---:|
| checking | 10,925 | 288,235,655.42 |
| savings | 5,894 | 162,278,015.97 |
| business | 1,523 | 40,012,117.69 |

## 4. 正常账户余额最高的五个网点

**自然语言问题**

正常账户余额最高的前 5 个网点是哪些？分别有多少个正常账户，余额合计是多少？

**答案**

Main Street Branch 排名第一，拥有 4,078 个正常账户，余额合计 108,808,721.73。其后依次为 Riverside Branch、Oak Park Branch、Harbor Branch 和 Union Square Branch。

**推荐 SQL**

```sql
SELECT b.id AS branch_id,
       b.name AS branch_name,
       COUNT(*) AS open_account_count,
       SUM(a.balance) AS total_balance
FROM branches AS b
JOIN accounts AS a ON a.branch_id = b.id
WHERE a.status = 'open'
GROUP BY b.id, b.name
ORDER BY total_balance DESC, b.id
LIMIT 5
```

**实际结果**

| branch_id | branch_name | open_account_count | total_balance |
|---:|---|---:|---:|
| 1 | Main Street Branch | 4,078 | 108,808,721.73 |
| 2 | Riverside Branch | 1,785 | 46,776,432.70 |
| 3 | Oak Park Branch | 1,286 | 33,246,808.25 |
| 4 | Harbor Branch | 1,132 | 30,390,361.13 |
| 5 | Union Square Branch | 967 | 26,232,631.72 |

## 5. 同时持有借记卡和贷记卡的客户

**自然语言问题**

在正常账户关联的有效银行卡中，同时持有至少一张借记卡和一张贷记卡的客户有多少位？

**答案**

符合“正常账户、有效银行卡、同时持有借记卡和贷记卡”条件的客户共有 **1,392 位**。

**推荐 SQL**

```sql
SELECT COUNT(*) AS customer_count
FROM (
    SELECT a.customer_id
    FROM accounts AS a
    JOIN cards AS c ON c.account_id = a.id
    WHERE a.status = 'open'
      AND c.status = 'active'
    GROUP BY a.customer_id
    HAVING COUNT(DISTINCT CASE WHEN c.type = 'debit' THEN c.id END) > 0
       AND COUNT(DISTINCT CASE WHEN c.type = 'credit' THEN c.id END) > 0
) AS eligible_customers
```

**实际结果**

| customer_count |
|---:|
| 1,392 |

## 6. 按来源和目标账户类型统计转账

**自然语言问题**

按来源账户类型和目标账户类型统计转账笔数及转账金额合计。

**答案**

九种有序账户类型组合共覆盖 **50,000 笔转账**。其中 `checking → checking` 的笔数和金额均最高，分别为 17,644 笔和 58,815,391.68。来源与目标使用两个独立的账户角色，不能合并为同一个 JOIN 条件。

**推荐 SQL**

```sql
SELECT source_account.type AS source_account_type,
       destination_account.type AS destination_account_type,
       COUNT(*) AS transfer_count,
       SUM(t.amount) AS total_transfer_amount
FROM transfers AS t
JOIN accounts AS source_account
  ON source_account.id = t.source_account_id
JOIN accounts AS destination_account
  ON destination_account.id = t.destination_account_id
GROUP BY source_account.type, destination_account.type
ORDER BY source_account.type, destination_account.type
```

**实际结果**

| source_account_type | destination_account_type | transfer_count | total_transfer_amount |
|---|---|---:|---:|
| business | business | 338 | 1,090,257.73 |
| business | checking | 2,360 | 7,827,720.90 |
| business | savings | 1,314 | 4,325,417.42 |
| checking | business | 2,464 | 8,296,406.53 |
| checking | checking | 17,644 | 58,815,391.68 |
| checking | savings | 9,306 | 30,961,486.19 |
| savings | business | 1,340 | 4,490,935.79 |
| savings | checking | 10,038 | 33,374,388.80 |
| savings | savings | 5,196 | 17,615,268.98 |

## 7. 同时持有股票和 ETF 的客户

**自然语言问题**

客户的投资组合中同时包含股票和 ETF 的客户有多少位？

**答案**

同时持有股票和 ETF 资产的客户共有 **1,243 位**。这里按客户汇总其全部投资资产，不要求两类资产必须属于同一个投资记录。

**推荐 SQL**

```sql
SELECT COUNT(*) AS customer_count
FROM (
    SELECT c.id AS customer_id
    FROM customers AS c
    JOIN investments AS i ON i.customer_id = c.id
    JOIN investment_assets AS ia ON ia.investment_id = i.id
    GROUP BY c.id
    HAVING COUNT(DISTINCT CASE WHEN ia.asset_type = 'stock' THEN ia.id END) > 0
       AND COUNT(DISTINCT CASE WHEN ia.asset_type = 'etf' THEN ia.id END) > 0
) AS eligible_customers
```

**实际结果**

| customer_count |
|---:|
| 1,243 |

## 8. 贷款与还款汇总

**自然语言问题**

全行贷款有多少笔，其中多少笔存在还款记录？还款记录共有多少条？贷款合同本金、累计还款金额、累计已还本金和累计已还利息分别是多少？

**答案**

全行共有 **3,000 笔贷款**，全部存在还款记录，共 50,000 条。贷款合同本金合计 607,369,423.95；累计还款 178,001,232.51，其中已还本金 152,739,732.48、已还利息 25,261,500.03，两项之和与累计还款一致。

**推荐 SQL**

```sql
WITH payment_totals AS (
    SELECT loan_id,
           COUNT(*) AS payment_count,
           SUM(amount) AS total_paid,
           SUM(principal_paid) AS total_principal_paid,
           SUM(interest_paid) AS total_interest_paid
    FROM loan_payments
    GROUP BY loan_id
)
SELECT COUNT(l.id) AS loan_count,
       COUNT(pt.loan_id) AS loans_with_payments,
       COALESCE(SUM(pt.payment_count), 0) AS payment_count,
       COALESCE(SUM(l.amount), 0) AS original_principal,
       COALESCE(SUM(pt.total_paid), 0) AS total_paid,
       COALESCE(SUM(pt.total_principal_paid), 0) AS total_principal_paid,
       COALESCE(SUM(pt.total_interest_paid), 0) AS total_interest_paid
FROM loans AS l
LEFT JOIN payment_totals AS pt ON pt.loan_id = l.id
```

**实际结果**

| loan_count | loans_with_payments | payment_count | original_principal | total_paid | total_principal_paid | total_interest_paid |
|---:|---:|---:|---:|---:|---:|---:|
| 3,000 | 3,000 | 50,000 | 607,369,423.95 | 178,001,232.51 | 152,739,732.48 | 25,261,500.03 |

## 9. 2025 年各季度 ATM 取款与 POS 消费

**自然语言问题**

按 2025 年各季度分别统计 ATM 取款和 POS 消费的交易笔数及金额合计。

**答案**

四个季度均存在 ATM 取款和 POS 消费记录。各季度 POS 消费金额均高于同期 ATM 取款金额；POS 消费金额最高的是第四季度，为 1,819,490.65，ATM 取款金额最高的是第二季度，为 625,980.00。

**推荐 SQL**

```sql
WITH channel_transactions AS (
    SELECT CONCAT(YEAR(`timestamp`), '-Q', QUARTER(`timestamp`)) AS quarter_key,
           'atm_withdrawal' AS channel,
           amount
    FROM atm_transactions
    WHERE transaction_type = 'withdrawal'
      AND `timestamp` >= '2025-01-01'
      AND `timestamp` < '2026-01-01'

    UNION ALL

    SELECT CONCAT(YEAR(`timestamp`), '-Q', QUARTER(`timestamp`)) AS quarter_key,
           'pos' AS channel,
           amount
    FROM pos_transactions
    WHERE `timestamp` >= '2025-01-01'
      AND `timestamp` < '2026-01-01'
)
SELECT quarter_key,
       channel,
       COUNT(*) AS transaction_count,
       SUM(amount) AS total_amount
FROM channel_transactions
GROUP BY quarter_key, channel
ORDER BY quarter_key, channel
```

**实际结果**

| quarter_key | channel | transaction_count | total_amount |
|---|---|---:|---:|
| 2025-Q1 | atm_withdrawal | 3,385 | 603,280.00 |
| 2025-Q1 | pos | 5,783 | 1,752,399.10 |
| 2025-Q2 | atm_withdrawal | 3,470 | 625,980.00 |
| 2025-Q2 | pos | 6,023 | 1,805,543.40 |
| 2025-Q3 | atm_withdrawal | 3,314 | 600,460.00 |
| 2025-Q3 | pos | 5,963 | 1,806,691.65 |
| 2025-Q4 | atm_withdrawal | 3,364 | 583,120.00 |
| 2025-Q4 | pos | 5,983 | 1,819,490.65 |

## 10. 重点网点账户、贷款与转出汇总

**自然语言问题**

对于正常账户余额最高的前 5 个网点，分别汇总正常账户数量及余额、有效贷款数量及合同本金、正常来源账户的转出笔数及金额；没有对应业务的指标补零。

**答案**

五个网点按正常账户余额排序，依次为 Main Street、Riverside、Oak Park、Harbor 和 Union Square。Main Street Branch 的正常来源账户转出笔数及金额均最高，分别为 10,249 笔和 33,838,758.65；有效贷款合同本金最高的是 Riverside Branch，为 25,940,320.09。

**推荐 SQL**

```sql
WITH account_totals AS (
    SELECT branch_id,
           COUNT(*) AS open_account_count,
           SUM(balance) AS open_account_balance
    FROM accounts
    WHERE status = 'open'
    GROUP BY branch_id
),
loan_totals AS (
    SELECT branch_id,
           COUNT(*) AS active_loan_count,
           SUM(amount) AS active_loan_amount
    FROM loans
    WHERE status = 'active'
    GROUP BY branch_id
),
transfer_totals AS (
    SELECT a.branch_id,
           COUNT(*) AS outbound_transfer_count,
           SUM(t.amount) AS outbound_transfer_amount
    FROM transfers AS t
    JOIN accounts AS a ON a.id = t.source_account_id
    WHERE a.status = 'open'
    GROUP BY a.branch_id
)
SELECT b.id AS branch_id,
       b.name AS branch_name,
       COALESCE(account_totals.open_account_count, 0) AS open_account_count,
       COALESCE(account_totals.open_account_balance, 0) AS open_account_balance,
       COALESCE(loan_totals.active_loan_count, 0) AS active_loan_count,
       COALESCE(loan_totals.active_loan_amount, 0) AS active_loan_amount,
       COALESCE(transfer_totals.outbound_transfer_count, 0) AS outbound_transfer_count,
       COALESCE(transfer_totals.outbound_transfer_amount, 0) AS outbound_transfer_amount
FROM branches AS b
LEFT JOIN account_totals ON account_totals.branch_id = b.id
LEFT JOIN loan_totals ON loan_totals.branch_id = b.id
LEFT JOIN transfer_totals ON transfer_totals.branch_id = b.id
ORDER BY open_account_balance DESC, b.id
LIMIT 5
```

**实际结果**

| branch_id | branch_name | open_account_count | open_account_balance | active_loan_count | active_loan_amount | outbound_transfer_count | outbound_transfer_amount |
|---:|---|---:|---:|---:|---:|---:|---:|
| 1 | Main Street Branch | 4,078 | 108,808,721.73 | 126 | 25,696,820.26 | 10,249 | 33,838,758.65 |
| 2 | Riverside Branch | 1,785 | 46,776,432.70 | 124 | 25,940,320.09 | 4,440 | 14,726,854.61 |
| 3 | Oak Park Branch | 1,286 | 33,246,808.25 | 119 | 23,093,143.29 | 3,034 | 10,377,286.20 |
| 4 | Harbor Branch | 1,132 | 30,390,361.13 | 111 | 24,741,271.31 | 2,791 | 9,248,567.99 |
| 5 | Union Square Branch | 967 | 26,232,631.72 | 109 | 23,488,148.50 | 2,455 | 8,356,264.18 |

## 11. 客户账户与银行卡全景

**自然语言问题**

客户 Nathan Gusikowski（客户 id 960，姓名在数据集中唯一）名下有哪些账户？分别列出每个账户的账号、类型、状态、余额，以及该账户关联的银行卡类型和状态。

**答案**

该客户共有 **4 个账户**，余额合计 **68,217.47**。其中 3 张银行卡为 `active`，1 张为 `blocked`；冻结账户 `8342282898` 仍挂着一张 `active` 借记卡，企业账户 `7867365535` 余额为负（-3,252.77，透支）。每张卡唯一对应一个账户，账户与卡为一对零/一关系，不会放大行数。

**推荐 SQL**

```sql
SELECT a.account_number,
       a.type,
       a.status,
       a.balance,
       c.type AS card_type,
       c.status AS card_status
FROM accounts AS a
LEFT JOIN cards AS c ON c.account_id = a.id
WHERE a.customer_id = (SELECT id FROM customers WHERE first_name = 'Nathan' AND last_name = 'Gusikowski')
ORDER BY a.id
```

**实际结果**

| account_number | type | status | balance | card_type | card_status |
|---|---|---|---:|---|---|
| 1215546610 | savings | open | 33,618.84 | credit | active |
| 0303873353 | checking | open | 14,331.17 | debit | blocked |
| 8342282898 | checking | frozen | 23,520.23 | debit | active |
| 7867365535 | business | open | -3,252.77 | debit | active |

## 12. 客户贷款与还款进度明细

**自然语言问题**

客户 Nathan Gusikowski 名下的贷款逐笔来看，合同本金、利率、期限、起始日和状态分别是什么？每笔贷款累计还款多少次、已还本金多少、还剩多少本金未还？

**答案**

该客户共有 **2 笔有效（active）贷款**，均为 60 期：`LN-34072600` 合同本金 9,388.42，已还本金 3,004.29，未还 6,384.13；`LN-80740902` 合同本金 11,933.80，已还本金 1,670.76，未还 10,263.04。未还本金合计 **16,647.17**。还款记录必须先按 `loan_id` 预聚合，否则一对多 JOIN 会放大合同本金。

**推荐 SQL**

```sql
SELECT l.loan_number,
       l.amount,
       l.interest_rate,
       l.term_months,
       DATE_FORMAT(l.start_date, '%Y-%m-%d') AS start_date,
       l.status,
       COALESCE(pt.payment_count, 0) AS payment_count,
       COALESCE(pt.total_principal_paid, 0) AS total_principal_paid,
       l.amount - COALESCE(pt.total_principal_paid, 0) AS outstanding_principal
FROM loans AS l
LEFT JOIN (
    SELECT loan_id,
           COUNT(*) AS payment_count,
           SUM(principal_paid) AS total_principal_paid
    FROM loan_payments
    GROUP BY loan_id
) AS pt ON pt.loan_id = l.id
WHERE l.customer_id = (SELECT id FROM customers WHERE first_name = 'Nathan' AND last_name = 'Gusikowski')
ORDER BY l.id
```

**实际结果**

| loan_number | amount | interest_rate | term_months | start_date | status | payment_count | total_principal_paid | outstanding_principal |
|---|---:|---:|---:|---|---|---:|---:|---:|
| LN-34072600 | 9,388.42 | 4.52 | 60 | 2020-09-04 | active | 19 | 3,004.29 | 6,384.13 |
| LN-80740902 | 11,933.80 | 5.60 | 60 | 2019-10-10 | active | 10 | 1,670.76 | 10,263.04 |

## 13. 客户综合画像

**自然语言问题**

请给出客户 Nathan Gusikowski 的完整画像：账户数量与余额合计、有效卡数量、有效贷款笔数与未还本金合计、投资组合数量与持仓市值（按买入价 × 数量计算），以及 2025 年全年转出和转入的笔数与金额合计。

**答案**

该客户有 **4 个账户**、余额合计 **68,217.47**，**3 张有效卡**，**2 笔有效贷款**、未还本金合计 **16,647.17**，**2 个投资组合**、持仓市值合计 **231,460.01**。2025 年转出 **2 笔**、金额 **11,200.69**；转入 **2 笔**、金额 **1,260.94**。各主题先按 `customer_id` 独立聚合，避免不同粒度相互放大。

**推荐 SQL**

```sql
SELECT c.id AS customer_id,
       CONCAT(c.first_name, ' ', c.last_name) AS customer_name,
       COALESCE(ac.account_count, 0) AS account_count,
       COALESCE(ac.total_balance, 0) AS total_balance,
       COALESCE(cd.active_card_count, 0) AS active_card_count,
       COALESCE(ln.active_loan_count, 0) AS active_loan_count,
       COALESCE(ln.outstanding_principal, 0) AS outstanding_principal,
       COALESCE(inv.portfolio_count, 0) AS portfolio_count,
       COALESCE(inv.holding_value, 0) AS holding_value,
       COALESCE(ot.outbound_count, 0) AS outbound_count,
       COALESCE(ot.outbound_amount, 0) AS outbound_amount,
       COALESCE(ic.inbound_count, 0) AS inbound_count,
       COALESCE(ic.inbound_amount, 0) AS inbound_amount
FROM customers AS c
LEFT JOIN (
    SELECT customer_id, COUNT(*) AS account_count, SUM(balance) AS total_balance
    FROM accounts GROUP BY customer_id
) AS ac ON ac.customer_id = c.id
LEFT JOIN (
    SELECT a.customer_id, COUNT(*) AS active_card_count
    FROM cards AS cd JOIN accounts AS a ON a.id = cd.account_id
    WHERE cd.status = 'active'
    GROUP BY a.customer_id
) AS cd ON cd.customer_id = c.id
LEFT JOIN (
    SELECT l.customer_id,
           COUNT(*) AS active_loan_count,
           SUM(l.amount - COALESCE(lpt.total_principal_paid, 0)) AS outstanding_principal
    FROM loans AS l
    LEFT JOIN (
        SELECT loan_id, SUM(principal_paid) AS total_principal_paid
        FROM loan_payments GROUP BY loan_id
    ) AS lpt ON lpt.loan_id = l.id
    WHERE l.status = 'active'
    GROUP BY l.customer_id
) AS ln ON ln.customer_id = c.id
LEFT JOIN (
    SELECT i.customer_id,
           COUNT(DISTINCT i.id) AS portfolio_count,
           ROUND(SUM(ia.quantity * ia.purchase_price), 2) AS holding_value
    FROM investments AS i
    LEFT JOIN investment_assets AS ia ON ia.investment_id = i.id
    GROUP BY i.customer_id
) AS inv ON inv.customer_id = c.id
LEFT JOIN (
    SELECT a.customer_id, COUNT(*) AS outbound_count, SUM(t.amount) AS outbound_amount
    FROM transfers AS t JOIN accounts AS a ON a.id = t.source_account_id
    WHERE t.timestamp >= '2025-01-01' AND t.timestamp < '2026-01-01'
    GROUP BY a.customer_id
) AS ot ON ot.customer_id = c.id
LEFT JOIN (
    SELECT a.customer_id, COUNT(*) AS inbound_count, SUM(t.amount) AS inbound_amount
    FROM transfers AS t JOIN accounts AS a ON a.id = t.destination_account_id
    WHERE t.timestamp >= '2025-01-01' AND t.timestamp < '2026-01-01'
    GROUP BY a.customer_id
) AS ic ON ic.customer_id = c.id
WHERE c.first_name = 'Nathan' AND c.last_name = 'Gusikowski'
```

**实际结果**

| customer_id | customer_name | account_count | total_balance | active_card_count | active_loan_count | outstanding_principal | portfolio_count | holding_value | outbound_count | outbound_amount | inbound_count | inbound_amount |
|---:|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 960 | Nathan Gusikowski | 4 | 68,217.47 | 3 | 2 | 16,647.17 | 2 | 231,460.01 | 2 | 11,200.69 | 2 | 1,260.94 |
