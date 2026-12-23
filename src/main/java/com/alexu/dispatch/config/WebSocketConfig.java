package com.alexu.dispatch.config;

import com.dispatch.realtime.auth.JwtHandshakeInterceptor;
import com.dispatch.realtime.handler.DispatchWebSocketHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

@Configuration
@EnableWebSocket
public class WebSocketConfig implements WebSocketConfigurer {
    private final DispatchWebSocketHandler dispatchWebSocketHandler;
    private final JwtHandshakeInterceptor jwtHandshakeInterceptor;
    public WebSocketConfig(
            DispatchWebSocketHandler dispatchWebSocketHandler,
            JwtHandshakeInterceptor jwtHandshakeInterceptor
    ) {
        this.dispatchWebSocketHandler = dispatchWebSocketHandler;
        this.jwtHandshakeInterceptor = jwtHandshakeInterceptor;
    }


    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(dispatchWebSocketHandler, "/ws")
                .addInterceptors(jwtHandshakeInterceptor)
                .setAllowedOriginPatterns("*");
    }

    @Bean
    public ServletServerContainerFactoryBean createWebSocketContainer() {
        ServletServerContainerFactoryBean container = new ServletServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(8*1024);
        container.setMaxBinaryMessageBufferSize(8*1024);
        container.setMaxSessionIdleTimeout(300_000L);  // 5 minutes idle timeout
        return container;
    }
}
