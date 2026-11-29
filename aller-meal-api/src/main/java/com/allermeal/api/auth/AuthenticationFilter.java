package com.allermeal.api.auth;

import com.allermeal.api.error.TraceIdFilter;
import com.allermeal.application.auth.AccessTokenClaims;
import com.allermeal.application.auth.RefreshService;
import com.allermeal.application.auth.RefreshSessionStatusResult;
import com.allermeal.application.auth.UnauthorizedAccessException;
import com.allermeal.application.port.out.AccessTokenIssuer;
import com.allermeal.application.port.out.UserRepository;
import com.allermeal.domain.user.EmailVerificationStatus;
import com.allermeal.domain.user.User;
import com.allermeal.domain.user.UserStatus;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Arrays;
import java.util.Optional;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

@Component
@Order(TraceIdFilter.ORDER + 2)
public final class AuthenticationFilter extends OncePerRequestFilter {

	public static final String AUTHENTICATED_USER_ATTRIBUTE = AuthenticationFilter.class.getName() + ".user";

	private final AccessTokenIssuer accessTokenIssuer;
	private final UserRepository userRepository;
	private final RefreshService refreshService;
	private final Clock clock;

	public AuthenticationFilter(AccessTokenIssuer accessTokenIssuer, UserRepository userRepository, RefreshService refreshService, Clock clock) {
		this.accessTokenIssuer = accessTokenIssuer;
		this.userRepository = userRepository;
		this.refreshService = refreshService;
		this.clock = clock;
	}

	@Override
	protected void doFilterInternal(
		HttpServletRequest request,
		HttpServletResponse response,
		FilterChain filterChain
	) throws ServletException, IOException {
		if (isPublicRequest(request)) {
			filterChain.doFilter(request, response);
			return;
		}
		if (!requestPath(request).startsWith("/api/v1/")) {
			filterChain.doFilter(request, response);
			return;
		}
		response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
		Optional<String> token = resolveToken(request);
		if (token.isEmpty()) {
			writeError(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "로그인이 필요합니다.");
			return;
		}
		AccessTokenClaims claims;
		try {
			claims = accessTokenIssuer.verify(token.get());
		} catch (RuntimeException exception) {
			writeError(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "로그인이 필요합니다.");
			return;
		}
		String expectedSessionId = request.getHeader("X-Expected-Session-Id");
		if (expectedSessionId != null && !expectedSessionId.equals(claims.sessionId())) {
			writeError(response, request, HttpStatus.UNAUTHORIZED, "SESSION_INACTIVE", "로그인 상태를 다시 확인해 주세요.");
			return;
		}
		if (expectedSessionId != null) {
			try {
				RefreshSessionStatusResult session = refreshService.sessionStatus(resolveCookie(request, AuthCookieWriter.REFRESH_TOKEN_COOKIE).orElse(null));
				if (!expectedSessionId.equals(session.sessionId()) || !claims.userId().value().equals(session.userId())) {
					writeError(response, request, HttpStatus.UNAUTHORIZED, "SESSION_INACTIVE", "로그인 상태를 다시 확인해 주세요.");
					return;
				}
			} catch (UnauthorizedAccessException exception) {
				writeError(response, request, HttpStatus.UNAUTHORIZED, "SESSION_INACTIVE", "로그인 상태를 다시 확인해 주세요.");
				return;
			} catch (DataAccessException exception) {
				writeError(response, request, HttpStatus.SERVICE_UNAVAILABLE, "AUTH_TEMPORARILY_UNAVAILABLE",
					"인증 서비스를 일시적으로 사용할 수 없습니다.");
				return;
			}
		}
		User user = userRepository.findById(claims.userId()).orElse(null);
		if (user == null) {
			writeError(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "로그인이 필요합니다.");
			return;
		}
		if (user.status() == UserStatus.SUSPENDED) {
			writeError(response, request, HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED",
				"계정 이용이 제한되었습니다. 문의가 필요하면 고객 지원에 연락해 주세요.");
			return;
		}
		if (claims.sessionVersion() != user.sessionVersion()) {
			writeError(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "로그인이 필요합니다.");
			return;
		}
		if (!isAllowedStatus(request, user)) {
			if (user.status() == UserStatus.WITHDRAWAL_PENDING
				&& user.withdrawalDueAt() != null && clock.instant().isBefore(user.withdrawalDueAt())) {
				writeError(response, request, HttpStatus.FORBIDDEN, "ACCOUNT_WITHDRAWAL_PENDING",
					"탈퇴 대기 중에는 탈퇴 조회와 취소만 이용하실 수 있습니다.");
				return;
			}
			writeError(response, request, HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "로그인이 필요합니다.");
			return;
		}
		if (user.emailVerificationStatus() != EmailVerificationStatus.VERIFIED) {
			writeError(response, request, HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED", "이메일 인증 후 이용해 주세요.");
			return;
		}
		request.setAttribute(AUTHENTICATED_USER_ATTRIBUTE, user);
		filterChain.doFilter(request, response);
	}

	private boolean isPublicRequest(HttpServletRequest request) {
		String path = requestPath(request);
		return path.equals("/api/v1/allergens")
			|| path.startsWith("/api/v1/public/")
			|| path.equals("/api/v1/auth/signup")
			|| path.equals("/api/v1/auth/login")
			|| path.equals("/api/v1/auth/refresh")
			|| path.equals("/api/v1/auth/session-status")
			|| path.equals("/api/v1/auth/refresh-operations")
			|| path.startsWith("/api/v1/auth/refresh-operations/")
			|| path.equals("/api/v1/auth/logout")
			|| path.equals("/api/v1/auth/email-verifications")
			|| path.equals("/api/v1/auth/email-verifications/confirm")
			|| path.equals("/api/v1/auth/password-resets")
			|| path.equals("/api/v1/auth/password-resets/confirm");
	}

	private boolean isAllowedStatus(HttpServletRequest request, User user) {
		if (user.status() == UserStatus.ACTIVE) {
			return true;
		}
		if (user.status() == UserStatus.WITHDRAWAL_PENDING
			&& requestPath(request).equals("/api/v1/account/profile") && request.getMethod().equals("GET")) {
			return user.withdrawalDueAt() != null && clock.instant().isBefore(user.withdrawalDueAt());
		}
		return user.status() == UserStatus.WITHDRAWAL_PENDING
			&& requestPath(request).equals("/api/v1/account/withdrawal")
			&& (request.getMethod().equals("GET")
				|| request.getMethod().equals("POST")
				|| request.getMethod().equals("DELETE"));
	}

	private String requestPath(HttpServletRequest request) {
		return UrlPathHelper.defaultInstance.getPathWithinApplication(request);
	}

	private Optional<String> resolveToken(HttpServletRequest request) {
		String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (authorization != null && authorization.startsWith("Bearer ")) {
			return Optional.of(authorization.substring("Bearer ".length()).trim())
				.filter(value -> !value.isBlank());
		}
		return resolveCookie(request, AuthCookieWriter.ACCESS_TOKEN_COOKIE);
	}

	private Optional<String> resolveCookie(HttpServletRequest request, String name) {
		Cookie[] cookies = request.getCookies();
		if (cookies == null) {
			return Optional.empty();
		}
		return Arrays.stream(cookies)
			.filter(cookie -> name.equals(cookie.getName()))
			.map(Cookie::getValue)
			.filter(value -> value != null && !value.isBlank())
			.findFirst();
	}

	private void writeError(
		HttpServletResponse response,
		HttpServletRequest request,
		HttpStatus status,
		String code,
		String message
	) throws IOException {
		response.setStatus(status.value());
		response.setContentType("application/json");
		response.setCharacterEncoding("UTF-8");
		response.getWriter().write("""
			{"error":{"code":"%s","message":"%s","details":{},"traceId":"%s"}}\
			""".formatted(code, message, traceId(request)));
	}

	private String traceId(HttpServletRequest request) {
		Object traceId = request.getAttribute(TraceIdFilter.TRACE_ID_ATTRIBUTE);
		if (traceId instanceof String value) {
			return value;
		}
		return "";
	}
}
