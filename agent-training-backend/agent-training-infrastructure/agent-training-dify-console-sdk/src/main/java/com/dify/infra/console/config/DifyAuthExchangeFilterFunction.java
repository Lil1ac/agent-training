package com.dify.infra.console.config;

import com.dify.infra.console.manager.DifyAuthManager;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import reactor.core.publisher.Mono;

@Slf4j
@Component
public class DifyAuthExchangeFilterFunction implements ExchangeFilterFunction {

    @Autowired
    private DifyAuthManager authManager;

    @Override
    public Mono<ClientResponse> filter(ClientRequest request, ExchangeFunction next) {
        // 如果是登录接口，跳过
        if (request.url().toString().contains("/login")) {
            return next.exchange(request);
        }

        String cookie = authManager.getAuthCookie();
        String csrfToken = authManager.getCsrfToken();

        ClientRequest.Builder builder = ClientRequest.from(request);
        
        if (cookie != null) {
            builder.header("Cookie", cookie);
        }
        if (csrfToken != null) {
            builder.header("X-CSRF-Token", csrfToken);
        }

        return next.exchange(builder.build());
    }
}
