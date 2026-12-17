# Wallet API

Create accounts, deposit paise and transfer money between accounts. Built with Java 21, Spring Boot 3.5, Spring Data JPA and H2.

## Run and test

Install a JDK 21 and run these commands from the project root. The Maven Wrapper downloads Maven and dependencies on first use.

| Task | macOS, Linux or Git Bash | Windows PowerShell |
| --- | --- | --- |
| Start on http://localhost:8080 | `./mvnw spring-boot:run` | `.\mvnw.cmd spring-boot:run` |
| Run all tests | `./mvnw test` | `.\mvnw.cmd test` |

For Docker, run `docker compose up --build`. The container runs as a non-root user and stores H2 files in the `wallet-data` volume. `docker compose down` keeps the volume. The local Java process uses a separate database under `./data/`.

This single-instance demo has no authentication. Keep it on a trusted machine and use test data.

## Try it

With the server running, paste the following into a second shell (Bash or Git Bash with curl and sed). It creates two accounts, deposits 5,000 paise into A and sends 2,000 to B.

```bash
base=http://localhost:8080

create_account() {
  curl -fsS -X POST "$base/accounts" | sed -nE 's/.*"id"[[:space:]]*:[[:space:]]*"([^"]+)".*/\1/p'
}

a=$(create_account)
b=$(create_account)
printf 'A = %s\nB = %s\n' "$a" "$b"

curl -fsS -w '\n' -X POST "$base/accounts/$a/deposit" \
  -H 'Content-Type: application/json' -H "Idempotency-Key: deposit-$a" \
  -d '{"amountPaise":5000}'

transfer() {
  curl -sS -w '\nHTTP %{http_code}\n' -X POST "$base/transfers" \
    -H 'Content-Type: application/json' -H "Idempotency-Key: transfer-$a" \
    -d "{\"fromAccountId\":\"$a\",\"toAccountId\":\"$b\",\"amountPaise\":$1}"
}

transfer 2000
transfer 2000   # 200, same receipt and no second debit
transfer 2001   # 409, same key with a different amount

curl -fsS -w '\n' "$base/accounts/$a"   # 3000
curl -fsS -w '\n' "$base/accounts/$b"   # 2000
```

**Check persistence.** Stop and restart the server from the same directory using the same run method. In the original curl shell, repeat `transfer 2000` and both balance reads. The transfer ID and balances should be unchanged.

## HTTP contract

All routes also accept the `/api/v1` prefix. IDs are UUIDs. Amounts must be positive JSON integers in paise (100 paise = ₹1).

| Request | Success |
| --- | --- |
| `POST /accounts` | 201 with a Location header, `id` and `balancePaise` of zero |
| `GET /accounts/{id}` | 200 with `id` and `balancePaise` |
| `POST /accounts/{id}/deposit` | 200 with the updated account |
| `POST /transfers` | 200 with a transfer ID, both account IDs, amount and both resulting balances |

Errors include `timestamp`, `status`, `error` and `message`. Invalid input and self-transfers return 400, missing accounts 404, conflicting keys 409, and insufficient funds or balance overflow 422.

## Correctness

- **Paise.** Java `long` and SQL `BIGINT` store all amounts. The API rejects fractional input. Checked addition prevents overflow, and H2 enforces `CHECK (balance_paise >= 0)`.
- **Transfers.** Each write runs in one transaction. Deposits lock one row. Transfers acquire pessimistic write locks in UUID order, then check funds and destination capacity before changing either balance. Opposite directions use the same lock order.
- **Retries.** Deposits and transfers accept an optional `Idempotency-Key` (1–255 characters, nonblank). Use a new key for each new operation. A SHA-256 hash covers the operation, account IDs in their original roles and amount. H2 reserves the key before account locks. The status and JSON body commit with the balance changes. Identical retries replay the original result, including business refusals. Input rejected by JSON parsing or Bean Validation consumes no key. Keys are shared across routes and retained for the life of the database.
- **Tests.** MockMvc exercises the HTTP layer against a separate in-memory H2 database. Tests cover direct SQL constraint violations, rollback, replay and 30 simultaneous requests competing for funds or the same key.

## One thing I'd change

For a multi-instance deployment, I'd move to PostgreSQL and record each transfer as two equal and opposite entries in an append-only ledger. That would let us audit every movement and rebuild balances from the entries.
