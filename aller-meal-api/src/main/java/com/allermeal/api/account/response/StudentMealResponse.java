package com.allermeal.api.account.response;

import com.allermeal.api.meal.response.MealOriginResponse;
import com.allermeal.application.student.StudentMealRiskResult;
import com.allermeal.domain.meal.Meal;
import com.allermeal.domain.meal.MealItemId;
import com.allermeal.domain.risk.MealItemRisk;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

public record StudentMealResponse(
	UUID mealId, LocalDate mealDate, String mealType, Instant sourceReceivedAt, String labelingStatus,
	String nutritionInfo, String originInfo, @Schema(nullable = true) List<MealOriginResponse> origins,
	@Schema(nullable = true) String riskLevel, @Schema(nullable = true) String riskVersion,
	List<StudentMealItemResponse> items
) {
	public static StudentMealResponse from(StudentMealRiskResult result) {
		Meal meal = result.meal();
		Map<MealItemId, MealItemRisk> riskByItem = result.risk() == null ? Map.of()
			: result.risk().itemRisks().stream().collect(Collectors.toMap(MealItemRisk::mealItemId, Function.identity()));
		return new StudentMealResponse(meal.id().value(), meal.mealDate(), meal.mealType().name(),
			meal.sourceReceivedAt(), meal.labelingStatus().name(), meal.nutritionInfo(), meal.originInfo(),
			MealOriginResponse.parseAllOrNull(meal.originInfo()),
			result.risk() == null ? null : result.risk().riskLevel().name(),
			result.risk() == null ? null : result.risk().riskVersion(),
			meal.items().stream().map(item -> StudentMealItemResponse.from(item, riskByItem.get(item.id()))).toList());
	}
}
