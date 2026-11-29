package com.allermeal.application.student;

import com.allermeal.application.meal.PublicMealQueryResult;
import com.allermeal.application.meal.PublicMealQueryService;
import com.allermeal.application.port.out.MealRepository;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.meal.Meal;
import com.allermeal.domain.meal.MealItemId;
import com.allermeal.domain.risk.ChildMealRisk;
import com.allermeal.domain.risk.ChildMealRiskCalculator;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.UserId;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

public final class StudentMealQueryService {
	private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
	private final StudentProfileService profiles;
	private final MealRepository meals;
	private final PublicMealQueryService publicMeals;
	private final Clock clock;

	public StudentMealQueryService(StudentProfileService profiles, MealRepository meals,
		PublicMealQueryService publicMeals, Clock clock) {
		this.profiles = profiles;
		this.meals = meals;
		this.publicMeals = publicMeals;
		this.clock = clock;
	}

	public StudentMealQueryResult findToday(UserId ownerId, long sessionVersion) {
		return findDaily(ownerId, sessionVersion, LocalDate.now(clock.withZone(SEOUL)));
	}

	public StudentMealQueryResult findDaily(UserId ownerId, long sessionVersion, LocalDate date) {
		Objects.requireNonNull(date, "조회 날짜는 null일 수 없습니다.");
		StudentAllergenSnapshot snapshot = profiles.findAllergenSnapshot(ownerId, sessionVersion);
		return query(snapshot, publicMeals.findDaily(snapshot.profile().schoolId(), date));
	}

	public StudentMealQueryResult findWeekly(UserId ownerId, long sessionVersion, LocalDate date) {
		Objects.requireNonNull(date, "조회 기준일은 null일 수 없습니다.");
		StudentAllergenSnapshot snapshot = profiles.findAllergenSnapshot(ownerId, sessionVersion);
		return query(snapshot, publicMeals.findWeekly(snapshot.profile().schoolId(), date));
	}

	private StudentMealQueryResult query(StudentAllergenSnapshot snapshot, PublicMealQueryResult publicResult) {
		StudentProfile profile = snapshot.profile();
		List<StudentMealRiskResult> evaluated;
		if (profile.allergenStatus() == StudentAllergenStatus.UNSET) {
			evaluated = publicResult.meals().stream().map(meal -> new StudentMealRiskResult(meal, null)).toList();
		} else {
			Map<MealItemId, List<Integer>> labels = meals.findAllergenCodesByMealIds(
				publicResult.meals().stream().map(Meal::id).toList());
			evaluated = publicResult.meals().stream().map(meal -> new StudentMealRiskResult(meal,
				risk(profile, snapshot.codes(), meal, labels))).toList();
		}
		return new StudentMealQueryResult(profile.schoolId(), profile.version(), profile.allergenStatus(),
			publicResult.rangeStart(), publicResult.rangeEnd(), publicResult.collectionStatus(),
			publicResult.retryAfterSeconds(), evaluated, publicResult.pendingTargets());
	}

	private ChildMealRisk risk(StudentProfile profile, List<Integer> codes, Meal meal,
		Map<MealItemId, List<Integer>> labels) {
		Map<MealItemId, List<Integer>> forMeal = meal.items().stream().collect(Collectors.toMap(
			item -> item.id(), item -> labels.getOrDefault(item.id(), List.of())));
		return ChildMealRiskCalculator.calculate(new ChildProfileId(profile.id()), codes, meal, forMeal);
	}
}
