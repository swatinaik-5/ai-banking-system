package com.ai.banking.transactions.client;

import com.ai.banking.transactions.client.dto.AccountHoldView;
import com.ai.banking.transactions.client.dto.CreditCommand;
import com.ai.banking.transactions.client.dto.CreditView;
import com.ai.banking.transactions.client.dto.HoldCommand;
import com.ai.banking.transactions.exceptions.AccountServiceException;
import java.util.function.Supplier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

@Component
public class HttpAccountServiceClient implements AccountServiceClient {

    private static final int MAX_ERROR_BODY = 300;

    private final RestClient restClient;

    public HttpAccountServiceClient(
            RestClient.Builder restClientBuilder,
            @Value("${account-service.base-url:http://localhost:8081}") String baseUrl) {
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
    }

    @Override
    public AccountHoldView createHold(Long accountId, HoldCommand command) {
        return execute("reserve funds", () -> restClient.post()
                .uri("/api/accounts/{accountId}/holds", accountId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(command)
                .retrieve()
                .body(AccountHoldView.class));
    }

    @Override
    public AccountHoldView captureHold(Long accountId, Long holdId) {
        return execute("capture hold", () -> restClient.post()
                .uri("/api/accounts/{accountId}/holds/{holdId}/capture", accountId, holdId)
                .retrieve()
                .body(AccountHoldView.class));
    }

    @Override
    public AccountHoldView releaseHold(Long accountId, Long holdId) {
        return execute("release hold", () -> restClient.post()
                .uri("/api/accounts/{accountId}/holds/{holdId}/release", accountId, holdId)
                .retrieve()
                .body(AccountHoldView.class));
    }

    @Override
    public CreditView credit(Long accountId, CreditCommand command) {
        return execute("credit account", () -> restClient.post()
                .uri("/api/accounts/{accountId}/credits", accountId)
                .contentType(MediaType.APPLICATION_JSON)
                .body(command)
                .retrieve()
                .body(CreditView.class));
    }

    private <T> T execute(String action, Supplier<T> call) {
        try {
            return call.get();
        } catch (RestClientResponseException ex) {
            throw new AccountServiceException(
                    "account-service rejected '" + action + "' with "
                            + ex.getStatusCode().value() + ": " + summarize(ex.getResponseBodyAsString()),
                    false,
                    ex);
        } catch (ResourceAccessException ex) {
            throw new AccountServiceException(
                    "account-service was unreachable during '" + action + "': " + ex.getMessage(),
                    true,
                    ex);
        }
    }

    private String summarize(String body) {
        if (body == null || body.isBlank()) {
            return "no response body";
        }
        String compact = body.replaceAll("\\s+", " ").trim();
        return compact.length() <= MAX_ERROR_BODY ? compact : compact.substring(0, MAX_ERROR_BODY) + "...";
    }
}
