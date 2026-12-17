package com.sample.wallet;

import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sample.wallet.dto.request.DepositRequest;
import com.sample.wallet.dto.response.AccountResponse;
import com.sample.wallet.repository.AccountRepository;
import com.sample.wallet.repository.IdempotencyRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
abstract class WalletApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired AccountRepository accounts;
    @Autowired IdempotencyRecordRepository records;

    @BeforeEach
    void clearDatabase() {
        records.deleteAllInBatch();
        accounts.deleteAllInBatch();
    }

    UUID createAccount(long initialBalance) throws Exception {
        String body = mvc.perform(post("/accounts"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        UUID id = json.readValue(body, AccountResponse.class).id();
        if (initialBalance > 0) {
            deposit(id, initialBalance, null).andExpect(status().isOk());
        }
        return id;
    }

    long balance(UUID id) throws Exception {
        String body = mvc.perform(get("/accounts/{id}", id))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readValue(body, AccountResponse.class).balancePaise();
    }

    ResultActions deposit(UUID id, long amount, String key) throws Exception {
        return postJson("/accounts/" + id + "/deposit", new DepositRequest(amount), key);
    }

    ResultActions postJson(String path, Object body, String key) throws Exception {
        var request = post(path).contentType(APPLICATION_JSON).content(json.writeValueAsBytes(body));
        if (key != null) {
            request.header("Idempotency-Key", key);
        }
        return mvc.perform(request);
    }
}
