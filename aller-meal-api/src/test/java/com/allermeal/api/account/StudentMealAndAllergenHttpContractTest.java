package com.allermeal.api.account;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.api.error.ApiExceptionHandler;
import com.allermeal.application.auth.AccessTokenClaims;
import com.allermeal.application.auth.RefreshService;
import com.allermeal.application.meal.PublicMealCollectionStatus;
import com.allermeal.application.meal.PublicMealTarget;
import com.allermeal.application.port.out.AccessTokenIssuer;
import com.allermeal.application.port.out.UserRepository;
import com.allermeal.application.student.*;
import com.allermeal.domain.meal.*;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.user.*;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

final class StudentMealAndAllergenHttpContractTest {
	private static final Instant NOW = Instant.parse("2026-11-18T00:00:00Z");
	private final LocalDate date = LocalDate.of(2026, 11, 18);
	private final SchoolId school = new SchoolId(UUID.randomUUID());
	private final User user = User.create(new UserId(UUID.randomUUID()),
		new EncryptedEmail("v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA=="),
		new EmailSearchHash("a".repeat(64)), new PasswordHash("hash"), NOW.minusSeconds(20))
		.verifyEmail(NOW.minusSeconds(19)).withProfile("학생", "STUDENT");
	private final UserRepository users = mock(UserRepository.class);
	private final AccessTokenIssuer tokens = mock(AccessTokenIssuer.class);
	private final RefreshService refresh = mock(RefreshService.class);
	private final StudentMealQueryService meals = mock(StudentMealQueryService.class);
	private final StudentAllergenService allergens = mock(StudentAllergenService.class);
	private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new StudentMealController(meals), new StudentAllergenController(allergens))
		.setControllerAdvice(new ApiExceptionHandler())
		.addFilters(new AuthenticationFilter(tokens, users, refresh, Clock.fixed(NOW, ZoneOffset.UTC))).build();

	@BeforeEach void authenticate() {
		when(tokens.verify("token")).thenReturn(new AccessTokenClaims(user.id(), user.role(), user.status(),
			user.emailVerificationStatus(), user.sessionVersion(), NOW.plusSeconds(60), "session"));
		when(users.findById(user.id())).thenReturn(Optional.of(user));
	}

	@Test void unsetStillReturnsMealAndCollectingStateWithoutChildIdentifierOrSafeRisk() throws Exception {
		Meal meal = new Meal(new MealId(UUID.randomUUID()), school, date, MealType.LUNCH, "v1", NOW,
			MealLabelingStatus.LABELED, "영양", "우유: 국내산",
			List.of(new MealItem(new MealItemId(UUID.randomUUID()), "우유", "우유(2)", 0, MealItemLabelingStatus.LABELED)));
		when(meals.findToday(user.id(), user.sessionVersion())).thenReturn(new StudentMealQueryResult(school, 0,
			StudentAllergenStatus.UNSET, date, date, PublicMealCollectionStatus.COLLECTING, 3,
			List.of(new StudentMealRiskResult(meal, null)), List.of(new PublicMealTarget(date, MealType.BREAKFAST))));
		mvc.perform(get("/api/v1/account/student-profile/meals/today").header("Authorization", "Bearer token"))
			.andExpect(status().isAccepted()).andExpect(header().string("Retry-After", "3"))
			.andExpect(header().string("Cache-Control", "no-store"))
			.andExpect(jsonPath("$.schoolId").value(school.value().toString()))
			.andExpect(jsonPath("$.profileVersion").value(0))
			.andExpect(jsonPath("$.allergenStatus").value("UNSET"))
			.andExpect(jsonPath("$.meals[0].items[0].name").value("우유"))
			.andExpect(jsonPath("$.meals[0].riskLevel").value(org.hamcrest.Matchers.nullValue()))
			.andExpect(jsonPath("$.meals[0].items[0].riskLevel").value(org.hamcrest.Matchers.nullValue()))
			.andExpect(jsonPath("$.childId").doesNotExist());
	}

	@Test void dailyWeeklyAndMissingSchoolHaveDistinctStatuses() throws Exception {
		when(meals.findDaily(user.id(), user.sessionVersion(), date)).thenReturn(new StudentMealQueryResult(school, 2,
			StudentAllergenStatus.NONE, date, date, PublicMealCollectionStatus.READY, null, List.of(), List.of()));
		mvc.perform(get("/api/v1/account/student-profile/meals/2026-11-18").header("Authorization", "Bearer token"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.rangeStart").value("2026-11-18"));
		when(meals.findWeekly(user.id(), user.sessionVersion(), date)).thenThrow(new StudentSchoolNotSetException());
		mvc.perform(get("/api/v1/account/student-profile/meals/weekly").param("date", "2026-11-18")
			.header("Authorization", "Bearer token"))
			.andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("STUDENT_SCHOOL_NOT_SET"));
		mvc.perform(get("/api/v1/account/student-profile/meals/weekly").param("date", "invalid")
			.header("Authorization", "Bearer token"))
			.andExpect(status().isBadRequest());
	}

	@Test void allergensSeparateUnsetFromNoneAndRejectContradictoryRequest() throws Exception {
		when(allergens.find(user.id(), user.sessionVersion()))
			.thenReturn(new StudentAllergenResult(StudentAllergenStatus.UNSET, List.of(), null));
		mvc.perform(get("/api/v1/account/student-profile/allergens").header("Authorization", "Bearer token"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UNSET"))
			.andExpect(jsonPath("$.allergenCodes").isEmpty()).andExpect(jsonPath("$.updatedAt").value(org.hamcrest.Matchers.nullValue()));
		when(allergens.replace(eq(user.id()), eq(user.sessionVersion()), eq(StudentAllergenStatus.NONE), any()))
			.thenReturn(new StudentAllergenResult(StudentAllergenStatus.NONE, List.of(), NOW));
		mvc.perform(put("/api/v1/account/student-profile/allergens").header("Authorization", "Bearer token")
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"NONE\",\"allergenCodes\":[]}"))
			.andExpect(status().isOk()).andExpect(jsonPath("$.status").value("NONE"));
		when(allergens.replace(eq(user.id()), eq(user.sessionVersion()), eq(StudentAllergenStatus.SET), any()))
			.thenThrow(new InvalidStudentAllergenRequestException());
		mvc.perform(put("/api/v1/account/student-profile/allergens").header("Authorization", "Bearer token")
			.contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SET\",\"allergenCodes\":[]}"))
			.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
	}
}
