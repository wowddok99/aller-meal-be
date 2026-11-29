package com.allermeal.application.student;

import com.allermeal.domain.meal.Meal;
import com.allermeal.domain.risk.ChildMealRisk;
import java.util.Objects;

public record StudentMealRiskResult(Meal meal, ChildMealRisk risk) {
	public StudentMealRiskResult { Objects.requireNonNull(meal, "급식은 null일 수 없습니다."); }
}
