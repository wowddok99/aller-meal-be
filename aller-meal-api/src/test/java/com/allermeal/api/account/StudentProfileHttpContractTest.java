package com.allermeal.api.account;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.api.auth.AuthenticationRequestProtectionFilter;
import com.allermeal.api.error.ApiExceptionHandler;
import com.allermeal.application.auth.AccessTokenClaims;
import com.allermeal.application.auth.RefreshService;
import com.allermeal.application.port.out.*;
import com.allermeal.application.port.out.result.AccountProfileDataResult;
import com.allermeal.application.student.StudentProfileService;
import com.allermeal.domain.school.School;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.*;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import jakarta.servlet.http.Cookie;
import org.springframework.http.MediaType;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

class StudentProfileHttpContractTest {
	private static final Instant NOW = Instant.parse("2026-11-18T00:00:00Z");
	private static final String CIPHER = "v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==";
	private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
	private final UserRepository users = mock(UserRepository.class);
	private final AccessTokenIssuer tokens = mock(AccessTokenIssuer.class);
	private final RefreshService refresh = mock(RefreshService.class);
	private final AccountProfileRepository accounts = mock(AccountProfileRepository.class);
	private final StudentProfileRepository profiles = mock(StudentProfileRepository.class);
	private final SchoolRepository schools = mock(SchoolRepository.class);
	private final SchoolCollectionSubscriptionRepository subscriptions = mock(SchoolCollectionSubscriptionRepository.class);
	private final NotificationRequestRepository notifications = mock(NotificationRequestRepository.class);
	private final StudentProfileService service = new StudentProfileService(accounts, profiles, schools, subscriptions,
		notifications, clock);
	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new StudentProfileController(service))
		.setControllerAdvice(new ApiExceptionHandler())
		.addFilters(new AuthenticationRequestProtectionFilter(mock(StringRedisTemplate.class), 20, Duration.ofMinutes(1), "http://localhost:3000"),
			new AuthenticationFilter(tokens, users, refresh, clock)).build();

	private User user(String usageType) {
		return User.create(new UserId(UUID.randomUUID()), new EncryptedEmail(CIPHER),
			new EmailSearchHash("a".repeat(64)), new PasswordHash("hash"), NOW.minusSeconds(10))
			.verifyEmail(NOW.minusSeconds(9)).withProfile("별명", usageType);
	}

	private void authenticate(User user) {
		when(tokens.verify("token")).thenReturn(new AccessTokenClaims(user.id(), user.role(), user.status(),
			user.emailVerificationStatus(), user.sessionVersion(), NOW.plusSeconds(60), "session"));
		when(users.findById(user.id())).thenReturn(Optional.of(user));
		when(accounts.findForUpdate(user.id())).thenReturn(Optional.of(new AccountProfileDataResult(
			user.displayName(), CIPHER, user.status(), user.emailVerificationStatus(), user.sessionVersion(),
			false, user.withdrawalDueAt(), user.role(), user.usageType())));
	}

	@Test void schoolUnsetIsSuccessfulAndAccountTypeIsAuthoritative() throws Exception {
		User student = user("STUDENT");
		authenticate(student);
		mvc.perform(get("/api/v1/account/student-profile").header("Authorization", "Bearer token"))
			.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.school").value(org.hamcrest.Matchers.nullValue()))
			.andExpect(jsonPath("$.version").value(org.hamcrest.Matchers.nullValue()));
		verify(profiles).findByOwnerId(student.id());
		mvc.perform(get("/api/v1/account/student-profile")).andExpect(status().isUnauthorized())
			.andExpect(header().string("Cache-Control", "no-store"));
		when(accounts.findForUpdate(student.id())).thenReturn(Optional.of(new AccountProfileDataResult(
			"별명", CIPHER, UserStatus.ACTIVE, EmailVerificationStatus.VERIFIED,
			student.sessionVersion(), false, null, UserRole.ADMIN, "PARENT")));
		mvc.perform(get("/api/v1/account/student-profile").header("Authorization", "Bearer token"))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("STUDENT_ACCESS_REQUIRED"));
		verify(profiles, times(1)).findByOwnerId(student.id());
	}

	@Test void saveRequiresValidSchoolAndKeepsOneSelfProfile() throws Exception {
		User student = user("STUDENT");
		authenticate(student);
		School school = school();
		String body = "{\"schoolId\":\"" + school.id().value() + "\"}";
		mvc.perform(put("/api/v1/account/student-profile").header("Authorization", "Bearer token")
			.contentType(MediaType.APPLICATION_JSON).content("{}"))
			.andExpect(status().isBadRequest());
		mvc.perform(put("/api/v1/account/student-profile").header("Authorization", "Bearer token")
			.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isNotFound());
		when(schools.findById(school.id())).thenReturn(Optional.of(school));
		when(profiles.insert(any())).thenAnswer(invocation -> invocation.getArgument(0));
		mvc.perform(put("/api/v1/account/student-profile").header("Authorization", "Bearer token")
			.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.school.id").value(school.id().value().toString()))
			.andExpect(jsonPath("$.version").value(0))
			.andExpect(jsonPath("$.childId").doesNotExist());
		verify(profiles).insert(any(StudentProfile.class));
		verify(subscriptions).registerChild(any());
	}

	@Test void sameSchoolIsIdempotentAndPendingCannotAccess() throws Exception {
		User student = user("STUDENT");
		authenticate(student);
		School school = school();
		StudentProfile current = StudentProfile.create(student.id(), school.id(), NOW);
		when(profiles.findByOwnerIdForUpdate(student.id())).thenReturn(Optional.of(current));
		when(schools.findById(school.id())).thenReturn(Optional.of(school));
		mvc.perform(put("/api/v1/account/student-profile").header("Authorization", "Bearer token")
			.contentType(MediaType.APPLICATION_JSON).content("{\"schoolId\":\"" + school.id().value() + "\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.version").value(0));
		verify(profiles, never()).insert(any());
		verify(profiles, never()).replaceSchool(any(), any(), any());
		verifyNoInteractions(subscriptions);
		User pending = student.requestWithdrawal(NOW.minusSeconds(2), NOW.plusSeconds(100));
		authenticate(pending);
		mvc.perform(get("/api/v1/account/student-profile").header("Authorization", "Bearer token"))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCOUNT_WITHDRAWAL_PENDING"));
	}

	@Test void cookieSchoolWriteRequiresMatchingOriginAndCsrfToken() throws Exception {
		User student = user("STUDENT");
		authenticate(student);
		School school = school();
		when(schools.findById(school.id())).thenReturn(Optional.of(school));
		when(profiles.insert(any())).thenAnswer(invocation -> invocation.getArgument(0));
		String body = "{\"schoolId\":\"" + school.id().value() + "\"}";
		mvc.perform(put("/api/v1/account/student-profile").cookie(new Cookie("access_token", "token"))
			.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isForbidden()).andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.error.code").value("CSRF_VALIDATION_FAILED"));
		mvc.perform(put("/api/v1/account/student-profile")
			.cookie(new Cookie("access_token", "token"), new Cookie("csrf_token", "matching"))
			.header("Origin", "http://localhost:3000").header("X-CSRF-Token", "matching")
			.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk());
		verify(profiles).insert(any());
	}

	@Test void lockedWithdrawalDeadlineWinsAfterFilterAcceptedActiveUser() throws Exception {
		User student = user("STUDENT");
		authenticate(student);
		when(accounts.findForUpdate(student.id())).thenReturn(Optional.of(new AccountProfileDataResult(
			"별명", CIPHER, UserStatus.WITHDRAWAL_PENDING, EmailVerificationStatus.VERIFIED,
			student.sessionVersion(), false, NOW.plusSeconds(1), UserRole.MEMBER, "STUDENT")));
		mvc.perform(get("/api/v1/account/student-profile").header("Authorization", "Bearer token"))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ACCOUNT_WITHDRAWAL_PENDING"));
		when(accounts.findForUpdate(student.id())).thenReturn(Optional.of(new AccountProfileDataResult(
			"별명", CIPHER, UserStatus.WITHDRAWAL_PENDING, EmailVerificationStatus.VERIFIED,
			student.sessionVersion(), false, NOW, UserRole.MEMBER, "STUDENT")));
		mvc.perform(get("/api/v1/account/student-profile").header("Authorization", "Bearer token"))
			.andExpect(status().isUnauthorized());
		verifyNoInteractions(profiles);
	}

	private School school() {
		return new School(new SchoolId(UUID.randomUUID()), "123", "A01", "테스트 학교", "주소", "서울");
	}
}
