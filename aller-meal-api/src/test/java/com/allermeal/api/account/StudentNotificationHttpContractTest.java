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
import com.allermeal.application.notification.NotificationHistoryResult;
import com.allermeal.application.port.out.*;
import com.allermeal.application.port.out.result.AccountProfileDataResult;
import com.allermeal.application.student.*;
import com.allermeal.domain.child.NotificationPreference;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.*;
import org.mockito.ArgumentCaptor;
import jakarta.servlet.http.Cookie;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

final class StudentNotificationHttpContractTest {
	private static final Instant NOW = Instant.parse("2026-11-18T00:00:00Z");
	private static final String CIPHER = "v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==";
	private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
	private final User user = User.create(new UserId(UUID.randomUUID()), new EncryptedEmail(CIPHER),
		new EmailSearchHash("a".repeat(64)), new PasswordHash("hash"), NOW.minusSeconds(10))
		.verifyEmail(NOW.minusSeconds(9)).withProfile("학생", "STUDENT");
	private final StudentProfile student = StudentProfile.create(user.id(), new SchoolId(UUID.randomUUID()), NOW);
	private final UserRepository users = mock(UserRepository.class);
	private final AccessTokenIssuer tokens = mock(AccessTokenIssuer.class);
	private final RefreshService refresh = mock(RefreshService.class);
	private final AccountProfileRepository accounts = mock(AccountProfileRepository.class);
	private final StudentProfileRepository profiles = mock(StudentProfileRepository.class);
	private final SchoolRepository schools = mock(SchoolRepository.class);
	private final SchoolCollectionSubscriptionRepository subscriptions = mock(SchoolCollectionSubscriptionRepository.class);
	private final ChildNotificationPreferenceRepository preferences = mock(ChildNotificationPreferenceRepository.class);
	private final NotificationRequestRepository requests = mock(NotificationRequestRepository.class);
	private final StudentProfileService studentProfiles = new StudentProfileService(accounts, profiles, schools, subscriptions,
		requests, clock);
	private final StudentNotificationPreferenceService preferenceService =
		new StudentNotificationPreferenceService(studentProfiles, preferences, requests, clock);
	private final StudentNotificationHistoryService historyService = new StudentNotificationHistoryService(studentProfiles, requests);
	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
		new StudentNotificationPreferenceController(preferenceService), new StudentNotificationHistoryController(historyService))
		.setControllerAdvice(new ApiExceptionHandler())
		.addFilters(new AuthenticationRequestProtectionFilter(mock(StringRedisTemplate.class), 20,
			Duration.ofMinutes(1), "http://localhost:3000"),
			new AuthenticationFilter(tokens, users, refresh, clock)).build();

	@BeforeEach void authenticate() {
		when(tokens.verify("token")).thenReturn(new AccessTokenClaims(user.id(), user.role(), user.status(),
			user.emailVerificationStatus(), user.sessionVersion(), NOW.plusSeconds(60), "session"));
		when(users.findById(user.id())).thenReturn(Optional.of(user));
		when(accounts.findForUpdate(user.id())).thenReturn(Optional.of(account("STUDENT")));
		when(profiles.findByOwnerId(user.id())).thenReturn(Optional.of(student));
		when(profiles.findByOwnerIdForUpdate(user.id())).thenReturn(Optional.of(new StudentProfile(
			student.id(), student.ownerId(), student.schoolId(), com.allermeal.domain.student.StudentAllergenStatus.NONE,
			0, 0, NOW, NOW, NOW)));
	}

	@Test void defaultIsOffWithoutSavingAndSavedPreferenceRestores() throws Exception {
		mvc.perform(get("/api/v1/account/student-profile/notification-preference").header("Authorization", "Bearer token"))
			.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.emailEnabled").value(false))
			.andExpect(jsonPath("$.notificationTime").value("08:30:00"))
			.andExpect(jsonPath("$.timezone").value("Asia/Seoul"))
			.andExpect(jsonPath("$.updatedAt").value(org.hamcrest.Matchers.nullValue()))
			.andExpect(jsonPath("$.childId").doesNotExist());
		verify(preferences, never()).upsertStudent(any(), any());
		when(preferences.upsertStudent(eq(user.id()), any())).thenAnswer(invocation -> Optional.of(invocation.getArgument(1)));
		mvc.perform(put("/api/v1/account/student-profile/notification-preference")
			.header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON)
			.content("{\"emailEnabled\":true,\"notificationTime\":\"09:15:00\",\"timezone\":\"Asia/Seoul\"}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.emailEnabled").value(true))
			.andExpect(jsonPath("$.notificationTime").value("09:15:00"));
		ArgumentCaptor<NotificationPreference> savedPreference = ArgumentCaptor.forClass(NotificationPreference.class);
		verify(preferences).upsertStudent(eq(user.id()), savedPreference.capture());
		NotificationPreference saved = savedPreference.getValue();
		when(preferences.findByStudentProfileIdAndOwnerId(any(), eq(user.id()))).thenReturn(Optional.of(saved));
		mvc.perform(get("/api/v1/account/student-profile/notification-preference").header("Authorization", "Bearer token"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.emailEnabled").value(true))
			.andExpect(jsonPath("$.notificationTime").value("09:15:00"));
	}

	@Test void enablingRequiresAllergenSetupButExistingEnabledCanStillBeChanged() throws Exception {
		when(profiles.findByOwnerIdForUpdate(user.id())).thenReturn(Optional.of(student));
		String body = "{\"emailEnabled\":true,\"notificationTime\":\"09:15:00\",\"timezone\":\"Asia/Seoul\"}";
		mvc.perform(put("/api/v1/account/student-profile/notification-preference")
			.header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("STUDENT_ALLERGEN_SETUP_REQUIRED"));
		verify(preferences, never()).upsertStudent(any(), any());
		NotificationPreference enabled = NotificationPreference.create(new com.allermeal.domain.child.ChildProfileId(student.id()),
			true, java.time.LocalTime.of(8, 30), "Asia/Seoul", com.allermeal.domain.common.EntityTimestamps.createdAt(NOW));
		when(preferences.findByStudentProfileIdAndOwnerId(any(), eq(user.id()))).thenReturn(Optional.of(enabled));
		when(preferences.upsertStudent(eq(user.id()), any())).thenAnswer(invocation -> Optional.of(invocation.getArgument(1)));
		mvc.perform(put("/api/v1/account/student-profile/notification-preference")
			.header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk());
	}

	@Test void invalidPreferenceAndMissingSchoolAreDistinct() throws Exception {
		mvc.perform(put("/api/v1/account/student-profile/notification-preference")
			.header("Authorization", "Bearer token").contentType(MediaType.APPLICATION_JSON)
			.content("{\"emailEnabled\":true,\"notificationTime\":\"09:15:00\",\"timezone\":\"UTC\"}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
		when(profiles.findByOwnerId(user.id())).thenReturn(Optional.empty());
		mvc.perform(get("/api/v1/account/student-profile/notification-preference").header("Authorization", "Bearer token"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("STUDENT_SCHOOL_NOT_SET"));
	}

	@Test void historyUsesSelfOnlyAndValidatesPagination() throws Exception {
		when(requests.findHistoryByStudent(eq(user.id()), any(), eq(2), eq(5)))
			.thenReturn(new NotificationHistoryResult(List.of(), 2, 5, 0));
		mvc.perform(get("/api/v1/account/student-profile/notifications").header("Authorization", "Bearer token")
			.param("page", "2").param("pageSize", "5"))
			.andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.page").value(2)).andExpect(jsonPath("$.pageSize").value(5))
			.andExpect(jsonPath("$.notifications").isEmpty());
		verify(requests).findHistoryByStudent(eq(user.id()), any(), eq(2), eq(5));
		verify(requests, never()).findHistoryByChild(any(), any(), anyInt(), anyInt());
		mvc.perform(get("/api/v1/account/student-profile/notifications").header("Authorization", "Bearer token")
			.param("pageSize", "101"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
		mvc.perform(get("/api/v1/account/student-profile/notifications").header("Authorization", "Bearer token")
			.param("page", "2147483647").param("pageSize", "100"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
	}

	@Test void parentCannotUseStudentHistoryAndCookieWriteNeedsCsrf() throws Exception {
		when(accounts.findForUpdate(user.id())).thenReturn(Optional.of(account("PARENT")));
		mvc.perform(get("/api/v1/account/student-profile/notifications").header("Authorization", "Bearer token"))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("STUDENT_ACCESS_REQUIRED"));
		when(accounts.findForUpdate(user.id())).thenReturn(Optional.of(account("STUDENT")));
		String body = "{\"emailEnabled\":false,\"notificationTime\":\"08:30:00\",\"timezone\":\"Asia/Seoul\"}";
		mvc.perform(put("/api/v1/account/student-profile/notification-preference")
			.cookie(new Cookie("access_token", "token")).contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("CSRF_VALIDATION_FAILED"));
		when(preferences.upsertStudent(eq(user.id()), any())).thenAnswer(invocation -> Optional.of(invocation.getArgument(1)));
		mvc.perform(put("/api/v1/account/student-profile/notification-preference")
			.cookie(new Cookie("access_token", "token"), new Cookie("csrf_token", "matching"))
			.header("Origin", "http://localhost:3000").header("X-CSRF-Token", "matching")
			.contentType(MediaType.APPLICATION_JSON).content(body))
			.andExpect(status().isOk());
	}

	private AccountProfileDataResult account(String usageType) {
		return new AccountProfileDataResult(user.displayName(), CIPHER, UserStatus.ACTIVE,
			EmailVerificationStatus.VERIFIED, user.sessionVersion(), false, null, user.role(), usageType);
	}
}
