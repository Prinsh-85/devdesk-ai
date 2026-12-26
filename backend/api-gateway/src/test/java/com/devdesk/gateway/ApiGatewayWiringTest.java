package com.devdesk.gateway;

import com.devdesk.gateway.security.HttpTokenStateClient;
import com.devdesk.gateway.security.SpoofedHeaderSanitizingFilter;
import com.devdesk.gateway.security.TokenVersionGatewayFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "eureka.client.enabled=false"
})
class ApiGatewayWiringTest {

    @Autowired
    private ApplicationContext context;

    @Test
    void fullProductionSecurityContextLoadsWithoutCircularDependencies() {
        assertThat(context.getBean(HttpTokenStateClient.class)).isNotNull();
        assertThat(context.getBean(SpoofedHeaderSanitizingFilter.class)).isNotNull();
        assertThat(context.getBean(TokenVersionGatewayFilter.class)).isNotNull();
        assertThat(context.getBean(ReactiveJwtDecoder.class)).isNotNull();
        assertThat(context.getBean(SecurityWebFilterChain.class)).isNotNull();
    }
}
