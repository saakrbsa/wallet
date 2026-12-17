package com.sample.wallet;

import java.util.UUID;

import com.sample.wallet.dto.request.TransferRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class WalletIntegrationTest extends WalletApiTest {

    @Autowired JdbcTemplate jdbc;

    @Test
    void createsAnEmptyAccountAndReturnsItsLocation() throws Exception {
        var response = mvc.perform(post("/api/v1/accounts"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isString())
                .andExpect(jsonPath("$.balancePaise").value(0))
                .andReturn().getResponse();
        String id = json.readTree(response.getContentAsString()).get("id").asText();
        assertThat(response.getHeader("Location")).endsWith("/api/v1/accounts/" + id);
        mvc.perform(get("/api/v1/accounts/{id}", id))
                .andExpect(status().isOk())
                .andExpect(content().string(response.getContentAsString()));
    }

    @Test
    void transfersAndReturnsTheCommittedBalances() throws Exception {
        UUID from = createAccount(5000);
        UUID to = createAccount(100);
        postJson("/transfers", new TransferRequest(from, to, 2000), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transferId").isString())
                .andExpect(jsonPath("$.fromAccountId").value(from.toString()))
                .andExpect(jsonPath("$.toAccountId").value(to.toString()))
                .andExpect(jsonPath("$.amountPaise").value(2000))
                .andExpect(jsonPath("$.fromBalancePaise").value(3000))
                .andExpect(jsonPath("$.toBalancePaise").value(2100));
        assertThat(balance(from)).isEqualTo(3000);
        assertThat(balance(to)).isEqualTo(2100);
    }

    @Test
    void canTransferTheLastPaise() throws Exception {
        UUID from = createAccount(1);
        UUID to = createAccount(0);
        postJson("/api/v1/transfers", new TransferRequest(from, to, 1), null)
                .andExpect(status().isOk());
        assertThat(balance(from)).isZero();
        assertThat(balance(to)).isOne();
    }

    @Test
    void refusesOverdraftWithoutChangingEitherAccount() throws Exception {
        UUID from = createAccount(100);
        UUID to = createAccount(50);
        postJson("/transfers", new TransferRequest(from, to, 101), null)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.timestamp").isString())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("Unprocessable Entity"))
                .andExpect(jsonPath("$.message").value("The source account has insufficient funds."));
        assertThat(balance(from)).isEqualTo(100);
        assertThat(balance(to)).isEqualTo(50);
    }

    @Test
    void rejectsMissingAccountsAndMalformedIds() throws Exception {
        UUID from = createAccount(100);
        UUID missing = UUID.randomUUID();
        mvc.perform(get("/accounts/{id}", missing))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
        deposit(missing, 1, null).andExpect(status().isNotFound());
        postJson("/transfers", new TransferRequest(from, missing, 50), null)
                .andExpect(status().isNotFound());
        mvc.perform(get("/accounts/invalid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Account ID must be a UUID."));
        assertThat(balance(from)).isEqualTo(100);
    }

    @Test
    void rejectsSelfTransfersAndMissingFields() throws Exception {
        UUID id = createAccount(100);
        postJson("/transfers", new TransferRequest(id, id, 1), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        postJson("/transfers", new TransferRequest(id, null, 1), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("toAccountId is required."));
        assertThat(balance(id)).isEqualTo(100);
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1, Long.MIN_VALUE})
    void rejectsNonPositiveAmounts(long amount) throws Exception {
        UUID from = createAccount(10);
        UUID to = createAccount(0);
        deposit(from, amount, null).andExpect(status().isBadRequest());
        postJson("/transfers", new TransferRequest(from, to, amount), null)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("amountPaise must be a positive integer."));
        assertThat(balance(from)).isEqualTo(10);
        assertThat(balance(to)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{", "{\"amountPaise\":null}", "{\"amountPaise\":1.5}",
            "{\"amountPaise\":1.0}", "{\"amountPaise\":\"5\"}", "{\"amountPaise\":9223372036854775808}",
            "{\"amountPaise\":1,\"amountPaise\":2}", "{\"amountPaise\":2} {}"})
    void neverCoercesMalformedAmounts(String payload) throws Exception {
        UUID id = createAccount(0);
        mvc.perform(post("/accounts/{id}/deposit", id).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.message").isNotEmpty());
        assertThat(balance(id)).isZero();
    }

    @Test
    void preventsOverflowBeforeDebitingTheSource() throws Exception {
        UUID from = createAccount(1);
        UUID to = createAccount(Long.MAX_VALUE);
        deposit(to, 1, null).andExpect(status().isUnprocessableEntity());
        postJson("/transfers", new TransferRequest(from, to, 1), "overflow")
                .andExpect(status().isUnprocessableEntity());
        assertThat(balance(from)).isOne();
        assertThat(balance(to)).isEqualTo(Long.MAX_VALUE);
    }

    @Test
    void h2EnforcesTheBalanceConstraintEvenForDirectSql() throws Exception {
        UUID id = createAccount(1);
        assertThatThrownBy(() -> jdbc.update("UPDATE accounts SET balance_paise = -1 WHERE id = ?", id))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("Check constraint");
        assertThat(balance(id)).isOne();
    }
}
