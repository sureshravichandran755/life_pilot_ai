package com.lifepilot.core.identity.internal;

import com.lifepilot.core.identity.CurrentUser;
import com.lifepilot.core.identity.SignedIn;
import com.lifepilot.core.identity.Users;
import com.lifepilot.core.system.ProblemException;
import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Supplies {@link SignedIn} and {@link CurrentUser} to controllers. */
@Configuration(proxyBeanMethods = false)
class CurrentUserConfiguration implements WebMvcConfigurer {

    private final Users users;

    CurrentUserConfiguration(Users users) {
        this.users = users;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new Resolver());
    }

    private class Resolver implements HandlerMethodArgumentResolver {

        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            var type = parameter.getParameterType();
            return type == SignedIn.class || type == CurrentUser.class;
        }

        @Override
        public Object resolveArgument(
                MethodParameter parameter,
                ModelAndViewContainer container,
                NativeWebRequest request,
                WebDataBinderFactory binders) {
            var signedIn = signedIn();
            return parameter.getParameterType() == SignedIn.class ? signedIn : registered(signedIn);
        }

        private SignedIn signedIn() {
            if (SecurityContextHolder.getContext().getAuthentication()
                            instanceof JwtAuthenticationToken authentication
                    && authentication.getToken().getSubject() != null) {
                var token = authentication.getToken();
                var signedInAt = token.getClaimAsInstant("auth_time");
                return new SignedIn(
                        token.getSubject(),
                        // Without the claim, the sign-in counts as old.
                        signedInAt == null ? java.time.Instant.EPOCH : signedInAt);
            }
            throw ProblemException.unauthenticated();
        }

        /** Looked up on every request, so that deleting an account takes effect at once. */
        private CurrentUser registered(SignedIn signedIn) {
            var user =
                    users.find(signedIn.keycloakId())
                            .orElseThrow(() ->
                                    new ProblemException(
                                            HttpStatus.FORBIDDEN,
                                            "registration-required",
                                            "Complete your registration to continue"));
            if (!user.active()) {
                throw ProblemException.unauthenticated();
            }
            return new CurrentUser(
                    user.id(), signedIn.keycloakId(), user.createdAt(), signedIn.signedInAt());
        }
    }
}
