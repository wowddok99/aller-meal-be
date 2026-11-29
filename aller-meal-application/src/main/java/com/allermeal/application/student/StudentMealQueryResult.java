package com.allermeal.application.student;

import com.allermeal.application.meal.PublicMealCollectionStatus;
import com.allermeal.application.meal.PublicMealTarget;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentAllergenStatus;
import java.time.LocalDate;
import java.util.List;

public record StudentMealQueryResult(SchoolId schoolId, long profileVersion, StudentAllergenStatus allergenStatus,
	LocalDate rangeStart, LocalDate rangeEnd, PublicMealCollectionStatus collectionStatus,
	Integer retryAfterSeconds, List<StudentMealRiskResult> meals, List<PublicMealTarget> pendingTargets) {
	public StudentMealQueryResult {
		meals = List.copyOf(meals);
		pendingTargets = List.copyOf(pendingTargets);
	}
}
