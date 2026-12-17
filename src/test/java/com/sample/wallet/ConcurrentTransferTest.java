package com.sample.wallet;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.sample.wallet.dto.request.TransferRequest;
import com.sample.wallet.dto.response.TransferResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(40)
class ConcurrentTransferTest extends WalletApiTest {

    private static final int WORKERS = 30;

    @Test
    void opposingTransfersConserveMoneyAtEveryStep() throws Exception {
        UUID a = createAccount(5000);
        UUID b = createAccount(5000);
        long total = balance(a) + balance(b);

        var responses = race(i -> {
            TransferRequest request = i % 2 == 0
                    ? new TransferRequest(a, b, 37)
                    : new TransferRequest(b, a, 13);
            return postJson("/transfers", request, null).andReturn().getResponse();
        });

        for (var response : responses) {
            assertThat(response.getStatus()).isEqualTo(200);
            var receipt = json.readValue(response.getContentAsString(), TransferResponse.class);
            assertThat(receipt.fromBalancePaise()).isNotNegative();
            assertThat(receipt.toBalancePaise()).isNotNegative();
            assertThat(receipt.fromBalancePaise() + receipt.toBalancePaise()).isEqualTo(total);
        }
        long net = (WORKERS / 2) * (37L - 13L);
        assertThat(balance(a)).isEqualTo(5000 - net);
        assertThat(balance(b)).isEqualTo(5000 + net);
        assertThat(balance(a) + balance(b)).isEqualTo(total);
    }

    @Test
    void racingWithdrawalsCannotSpendTheSamePaise() throws Exception {
        UUID a = createAccount(100);
        UUID b = createAccount(0);
        var request = new TransferRequest(a, b, 10);
        var responses = race(i -> postJson("/transfers", request, "payment-" + i).andReturn().getResponse());

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(200, 422);
        assertThat(responses.stream().filter(r -> r.getStatus() == 200).count()).isEqualTo(10);
        assertThat(balance(a)).isZero();
        assertThat(balance(b)).isEqualTo(100);
    }

    @Test
    void concurrentRetriesHaveOneEffectAndOneReceipt() throws Exception {
        UUID a = createAccount(100);
        UUID b = createAccount(0);
        var request = new TransferRequest(a, b, 10);
        var responses = race(i -> postJson("/transfers", request, "same-key").andReturn().getResponse());

        String first = responses.getFirst().getContentAsString();
        for (var response : responses) {
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsString()).isEqualTo(first);
        }
        assertThat(records.count()).isOne();
        assertThat(balance(a)).isEqualTo(90);
        assertThat(balance(b)).isEqualTo(10);
    }

    @Test
    void differentDepositsCannotClaimTheSameKey() throws Exception {
        UUID a = createAccount(0);
        UUID b = createAccount(0);
        var responses = race(i -> deposit(i % 2 == 0 ? a : b, 1, "contested").andReturn().getResponse());

        assertThat(responses).extracting(MockHttpServletResponse::getStatus).containsOnly(200, 409);
        assertThat(responses.stream().filter(r -> r.getStatus() == 200).count()).isEqualTo(WORKERS / 2);
        assertThat(balance(a) + balance(b)).isOne();
        assertThat(records.count()).isOne();
    }

    private List<MockHttpServletResponse> race(Request request) throws Exception {
        var ready = new CountDownLatch(WORKERS);
        var start = new CountDownLatch(1);
        List<Future<MockHttpServletResponse>> futures = new ArrayList<>();
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < WORKERS; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    if (!start.await(10, TimeUnit.SECONDS)) {
                        throw new AssertionError("Start signal timed out");
                    }
                    return request.run(index);
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            List<MockHttpServletResponse> results = new ArrayList<>();
            for (var future : futures) {
                results.add(future.get(15, TimeUnit.SECONDS));
            }
            return results;
        }
    }

    @FunctionalInterface
    private interface Request {
        MockHttpServletResponse run(int index) throws Exception;
    }
}
