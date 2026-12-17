package com.sample.wallet;

import java.util.UUID;

import com.sample.wallet.dto.request.DepositRequest;
import com.sample.wallet.dto.request.TransferRequest;
import com.sample.wallet.service.WalletService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class IdempotencyIntegrationTest extends WalletApiTest {

    @Test
    void depositReplaysTheOriginalSnapshotAcrossAliases() throws Exception {
        UUID id = createAccount(0);
        String original = deposit(id, 5000, "fund")
                .andExpect(status().isOk()).andExpect(jsonPath("$.balancePaise").value(5000))
                .andReturn().getResponse().getContentAsString();

        deposit(id, 1, null).andExpect(status().isOk());
        postJson("/api/v1/accounts/" + id + "/deposit", new DepositRequest(5000), "fund")
                .andExpect(status().isOk()).andExpect(content().string(original));
        deposit(id, 5001, "fund").andExpect(status().isConflict())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"))
                .andExpect(jsonPath("$.message").isNotEmpty());

        assertThat(balance(id)).isEqualTo(5001);
        assertThat(records.count()).isOne();
    }

    @Test
    void transferReplaysTheSameReceiptRegardlessOfFieldOrder() throws Exception {
        UUID from = createAccount(5000);
        UUID to = createAccount(0);
        String receipt = postJson("/transfers", new TransferRequest(from, to, 2000), "pay")
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();

        mvc.perform(post("/transfers").header("Idempotency-Key", "pay")
                        .contentType(APPLICATION_JSON).content("""
                                { "amountPaise": 2000, "toAccountId": "%s", "fromAccountId": "%s" }
                                """.formatted(to, from)))
                .andExpect(status().isOk()).andExpect(content().string(receipt));
        postJson("/transfers", new TransferRequest(from, to, 2001), "pay")
                .andExpect(status().isConflict());
        postJson("/transfers", new TransferRequest(to, from, 2000), "pay")
                .andExpect(status().isConflict());
        assertThat(balance(from)).isEqualTo(3000);
        assertThat(balance(to)).isEqualTo(2000);
    }

    @Test
    void keysAreBoundToBothOperationAndTarget() throws Exception {
        UUID a = createAccount(0);
        UUID b = createAccount(0);
        deposit(a, 10, "once").andExpect(status().isOk());
        deposit(b, 10, "once").andExpect(status().isConflict());
        postJson("/transfers", new TransferRequest(a, b, 10), "once")
                .andExpect(status().isConflict());
        assertThat(balance(a)).isEqualTo(10);
        assertThat(balance(b)).isZero();
    }

    @Test
    void replaysRefusalIncludingOriginalTimestampAfterFundsArrive() throws Exception {
        UUID a = createAccount(0);
        UUID b = createAccount(0);
        TransferRequest request = new TransferRequest(a, b, 30);
        String refusal = postJson("/transfers", request, "declined")
                .andExpect(status().isUnprocessableEntity()).andReturn().getResponse().getContentAsString();
        deposit(a, 50, null).andExpect(status().isOk());
        postJson("/transfers", request, "declined")
                .andExpect(status().isUnprocessableEntity()).andExpect(content().string(refusal));
        assertThat(balance(a)).isEqualTo(50);
        assertThat(balance(b)).isZero();
    }

    @Test
    void rollbackDiscardsBothBalancesAndTheKey(@Autowired TransactionTemplate transactions,
            @Autowired WalletService wallet) throws Exception {
        UUID a = createAccount(50);
        UUID b = createAccount(0);
        TransferRequest payment = new TransferRequest(a, b, 10);

        transactions.executeWithoutResult(tx -> {
            wallet.transfer(payment, "retry");
            accounts.flush();
            assertThat(records.existsById("retry")).isTrue();
            assertThat(wallet.getAccount(a).balancePaise()).isEqualTo(40);
            tx.setRollbackOnly();
        });

        assertThat(records.existsById("retry")).isFalse();
        assertThat(balance(a)).isEqualTo(50);
        assertThat(balance(b)).isZero();
        postJson("/transfers", payment, "retry").andExpect(status().isOk());
        assertThat(balance(a)).isEqualTo(40);
        assertThat(balance(b)).isEqualTo(10);
    }

    @Test
    void invalidInputDoesNotConsumeAKey() throws Exception {
        UUID id = createAccount(0);
        deposit(id, 1, " ").andExpect(status().isBadRequest());
        deposit(id, 1, "x".repeat(256)).andExpect(status().isBadRequest());
        deposit(id, 0, "valid").andExpect(status().isBadRequest());
        deposit(id, 10, "valid").andExpect(status().isOk());
        assertThat(balance(id)).isEqualTo(10);
        assertThat(records.count()).isOne();
    }
}
