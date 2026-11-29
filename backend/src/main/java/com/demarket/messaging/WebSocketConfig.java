package com.demarket.messaging;

import com.demarket.common.config.AppProperties;
import com.demarket.common.security.AuthenticatedUser;
import com.demarket.common.security.JwtService;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

/**
 * Real-time chat over STOMP/WebSocket at {@code wss://host/ws}. Clients authenticate in the STOMP CONNECT frame with
 * the same bearer token as the REST API, may only subscribe to their own {@code /user/queue/**} destinations and
 * cannot publish (messages are sent via REST so they are validated, persisted and moderated in one place).
 */
@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final JwtService jwt;
    private final AppProperties props;

    public WebSocketConfig(JwtService jwt, AppProperties props) {
        this.jwt = jwt;
        this.props = props;
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        // Native mobile clients send no Origin header; browsers are limited to the configured origins.
        registry.addEndpoint("/ws").setAllowedOrigins(props.getCors().getAllowedOrigins().toArray(new String[0]));
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        registry.enableSimpleBroker("/queue");
        registry.setUserDestinationPrefix("/user");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(new ChannelInterceptor() {
            @Override
            public Message<?> preSend(Message<?> message, MessageChannel channel) {
                StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
                if (accessor == null || accessor.getCommand() == null) return message;
                StompCommand cmd = accessor.getCommand();

                if (StompCommand.CONNECT.equals(cmd)) {
                    String header = accessor.getFirstNativeHeader("Authorization");
                    if (header == null || !header.startsWith("Bearer ")) throw new MessagingException("Unauthorized");
                    AuthenticatedUser user = jwt.parse(header.substring(7).trim()).orElseThrow(() -> new MessagingException("Unauthorized"));
                    var auth = new UsernamePasswordAuthenticationToken(user, null,
                            user.getRoles().stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList());
                    accessor.setUser(auth);
                } else if (StompCommand.SUBSCRIBE.equals(cmd)) {
                    String dest = accessor.getDestination();
                    if (accessor.getUser() == null || dest == null || !dest.startsWith("/user/queue/")) {
                        throw new MessagingException("Forbidden destination");
                    }
                } else if (StompCommand.SEND.equals(cmd)) {
                    throw new MessagingException("Publishing is not allowed; use the REST API");
                }
                return message;
            }
        });
    }
}
