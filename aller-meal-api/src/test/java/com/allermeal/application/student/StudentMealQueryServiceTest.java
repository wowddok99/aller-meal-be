package com.allermeal.application.student;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.allermeal.api.account.response.StudentMealQueryResponse;
import com.allermeal.api.meal.response.PersonalizedMealQueryResponse;
import com.allermeal.application.meal.PublicMealCollectionStatus;
import com.allermeal.application.meal.PublicMealQueryResult;
import com.allermeal.application.meal.PublicMealQueryService;
import com.allermeal.application.meal.PublicMealTarget;
import com.allermeal.application.meal.PersonalizedMealQueryService;
import com.allermeal.application.port.out.ChildAllergenRepository;
import com.allermeal.application.port.out.result.ChildAllergenSetupResult;
import com.allermeal.application.port.out.ChildProfileRepository;
import com.allermeal.application.port.out.CollectionJobRepository;
import com.allermeal.application.port.out.MealCollectionDispatcher;
import com.allermeal.application.port.out.MealRepository;
import com.allermeal.application.port.out.PublicMealQueryCache;
import com.allermeal.application.port.out.SchoolRepository;
import com.allermeal.domain.child.ChildProfile;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.meal.*;
import com.allermeal.domain.school.School;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.UserId;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

final class StudentMealQueryServiceTest {
	private static final Instant NOW = Instant.parse("2026-11-17T16:00:00Z");
	private final UserId owner = new UserId(UUID.randomUUID());
	private final SchoolId school = new SchoolId(UUID.randomUUID());
	private final LocalDate date = LocalDate.of(2026, 11, 18);
	private final MealItem labeled = new MealItem(new MealItemId(UUID.randomUUID()), "우유", "우유(2)", 0, MealItemLabelingStatus.LABELED);
	private final MealItem unknown = new MealItem(new MealItemId(UUID.randomUUID()), "국", "국", 0, MealItemLabelingStatus.UNKNOWN);
	private final StudentProfileService profiles = mock(StudentProfileService.class);
	private final MealRepository meals = mock(MealRepository.class);
	private final PublicMealQueryService publicMeals = mock(PublicMealQueryService.class);
	private final StudentMealQueryService service = new StudentMealQueryService(profiles, meals, publicMeals,
		Clock.fixed(NOW, ZoneOffset.UTC));

	@Test void schoolOnlyShowsRealMealWithoutSafeRiskOrLabelLookup() {
		StudentProfile profile = StudentProfile.create(owner, school, NOW);
		when(profiles.findAllergenSnapshot(owner, 0)).thenReturn(new StudentAllergenSnapshot(profile, List.of()));
		Meal meal = meal(labeled, MealLabelingStatus.LABELED);
		when(publicMeals.findDaily(school, date)).thenReturn(result(PublicMealCollectionStatus.READY, List.of(meal), List.of()));
		StudentMealQueryResult found = service.findToday(owner, 0);
		assertEquals(StudentAllergenStatus.UNSET, found.allergenStatus());
		assertEquals(school, found.schoolId());
		assertEquals(0, found.profileVersion());
		assertNull(found.meals().getFirst().risk());
		StudentMealQueryResponse response = StudentMealQueryResponse.from(found);
		assertEquals("우유", response.meals().getFirst().items().getFirst().name());
		assertNull(response.meals().getFirst().riskLevel());
		assertNull(response.meals().getFirst().riskVersion());
		assertNull(response.meals().getFirst().items().getFirst().riskLevel());
		verifyNoInteractions(meals);
	}

	@Test void explicitNoneStillKeepsUnknownAndCollectingAsUnsafe() {
		StudentProfile profile = student(StudentAllergenStatus.NONE);
		when(profiles.findAllergenSnapshot(owner, 0)).thenReturn(new StudentAllergenSnapshot(profile, List.of()));
		Meal meal = meal(unknown, MealLabelingStatus.UNKNOWN);
		List<PublicMealTarget> pending = List.of(new PublicMealTarget(date, MealType.BREAKFAST));
		when(publicMeals.findDaily(school, date)).thenReturn(result(PublicMealCollectionStatus.COLLECTING, List.of(meal), pending));
		when(meals.findAllergenCodesByMealIds(List.of(meal.id()))).thenReturn(Map.of());
		StudentMealQueryResult found = service.findDaily(owner, 0, date);
		assertEquals(PublicMealCollectionStatus.COLLECTING, found.collectionStatus());
		assertEquals(3, found.retryAfterSeconds());
		assertEquals("UNKNOWN", found.meals().getFirst().risk().riskLevel().name());
		assertEquals("UNKNOWN", StudentMealQueryResponse.from(found).meals().getFirst().items().getFirst().riskLevel());
	}

	@Test void selectedAllergenRiskUsesSavedCodesAndWeeklySchool() {
		StudentProfile profile = student(StudentAllergenStatus.SET);
		when(profiles.findAllergenSnapshot(owner, 0)).thenReturn(new StudentAllergenSnapshot(profile, List.of(2)));
		Meal meal = meal(labeled, MealLabelingStatus.LABELED);
		LocalDate monday = date.minusDays(2);
		when(publicMeals.findWeekly(school, date)).thenReturn(new PublicMealQueryResult(school, monday,
			monday.plusDays(6), PublicMealCollectionStatus.READY, null, List.of(meal), List.of()));
		when(meals.findAllergenCodesByMealIds(List.of(meal.id()))).thenReturn(Map.of(labeled.id(), List.of(2)));
		StudentMealQueryResult found = service.findWeekly(owner, 0, date);
		assertEquals("RISKY", found.meals().getFirst().risk().riskLevel().name());
		assertEquals(List.of(2), StudentMealQueryResponse.from(found).meals().getFirst().items().getFirst().matchedAllergenCodes());
		assertEquals(monday, found.rangeStart());
		assertEquals(school.value(), StudentMealQueryResponse.from(found).schoolId());
	}

	@Test void schoolOnlyMealQueryRequestsMissingCollectionThroughExistingProducer() {
		SchoolRepository schools = mock(SchoolRepository.class);
		CollectionJobRepository jobs = mock(CollectionJobRepository.class);
		MealCollectionDispatcher dispatcher = mock(MealCollectionDispatcher.class);
		PublicMealQueryCache cache = mock(PublicMealQueryCache.class);
		when(schools.findById(school)).thenReturn(Optional.of(new School(school, "TEST", "OFFICE", "테스트 학교", "주소", "서울")));
		when(jobs.createOrGetActive(any(), any())).thenAnswer(invocation -> invocation.getArgument(0));
		when(cache.tryAcquireDispatch(eq(school), any())).thenReturn(true);
		StudentProfile profile = StudentProfile.create(owner, school, NOW);
		when(profiles.findAllergenSnapshot(owner, 0)).thenReturn(new StudentAllergenSnapshot(profile, List.of()));
		var publicQuery = new PublicMealQueryService(schools, meals, jobs, dispatcher, cache, Clock.fixed(NOW, ZoneOffset.UTC));
		var studentQuery = new StudentMealQueryService(profiles, meals, publicQuery, Clock.fixed(NOW, ZoneOffset.UTC));

		StudentMealQueryResult found = studentQuery.findDaily(owner, 0, date);

		assertEquals(PublicMealCollectionStatus.COLLECTING, found.collectionStatus());
		assertEquals(3, found.retryAfterSeconds());
		assertEquals(3, found.pendingTargets().size());
		verify(jobs, times(3)).createOrGetActive(any(), any());
		verify(dispatcher, times(3)).dispatch(any());
		verifyNoInteractions(publicMeals);
	}

	@Test void parentMealStillUsesChildAllergensAndReturnsChildRisk() {
		ChildProfileRepository children = mock(ChildProfileRepository.class);
		ChildAllergenRepository childAllergens = mock(ChildAllergenRepository.class);
		ChildProfileId childId = new ChildProfileId(UUID.randomUUID());
		ChildProfile child = ChildProfile.create(childId, owner, "자녀", 3, 2, school, NOW);
		Meal meal = meal(labeled, MealLabelingStatus.LABELED);
		when(children.findByIdAndOwnerId(childId, owner)).thenReturn(Optional.of(child));
		when(childAllergens.find(owner, childId)).thenReturn(Optional.of(new ChildAllergenSetupResult(StudentAllergenStatus.SET, List.of(2), 7)));
		when(publicMeals.findDaily(school, date)).thenReturn(result(PublicMealCollectionStatus.READY, List.of(meal), List.of()));
		when(meals.findAllergenCodesByMealIds(List.of(meal.id()))).thenReturn(Map.of(labeled.id(), List.of(2)));
		var parentQuery = new PersonalizedMealQueryService(children, childAllergens, meals, publicMeals,
			Clock.fixed(NOW, ZoneOffset.UTC));

		var found = parentQuery.findDaily(owner, childId, date);

		assertEquals(childId, found.childProfileId());
		assertEquals(school, found.schoolId());
		assertEquals(StudentAllergenStatus.SET, found.allergenStatus());
		assertEquals(7, found.profileVersion());
		assertEquals(7, PersonalizedMealQueryResponse.from(found).profileVersion());
		assertEquals("RISKY", found.meals().getFirst().risk().riskLevel().name());

		when(childAllergens.find(owner, childId)).thenReturn(Optional.of(new ChildAllergenSetupResult(StudentAllergenStatus.UNSET, List.of())));
		var unset = parentQuery.findDaily(owner, childId, date);
		assertEquals(StudentAllergenStatus.UNSET, unset.allergenStatus());
		assertEquals(meal, unset.meals().getFirst().meal());
		var response = PersonalizedMealQueryResponse.from(unset).meals().getFirst();
		assertEquals("UNKNOWN", response.riskLevel());
		assertEquals("UNKNOWN", response.items().getFirst().riskLevel());
		assertEquals(List.of(), response.items().getFirst().matchedAllergenCodes());

		when(childAllergens.find(owner, childId)).thenReturn(Optional.of(new ChildAllergenSetupResult(StudentAllergenStatus.NONE, List.of())));
		var none = parentQuery.findDaily(owner, childId, date).meals().getFirst().risk();
		assertEquals("SAFE", none.riskLevel().name());
		assertNotEquals(none.riskVersion(), response.riskVersion());
		verify(meals, times(2)).findAllergenCodesByMealIds(List.of(meal.id()));
	}

	private StudentProfile student(StudentAllergenStatus status) {
		return new StudentProfile(UUID.randomUUID(), owner, school, status, 2, 2, NOW, NOW, NOW);
	}

	private Meal meal(MealItem item, MealLabelingStatus status) {
		return new Meal(new MealId(UUID.randomUUID()), school, date, MealType.LUNCH, "v1", NOW,
			status, "영양 정보", "우유: 국내산", List.of(item));
	}

	private PublicMealQueryResult result(PublicMealCollectionStatus status, List<Meal> data, List<PublicMealTarget> pending) {
		return new PublicMealQueryResult(school, date, date, status,
			status == PublicMealCollectionStatus.READY ? null : PublicMealQueryService.RETRY_AFTER_SECONDS, data, pending);
	}
}
