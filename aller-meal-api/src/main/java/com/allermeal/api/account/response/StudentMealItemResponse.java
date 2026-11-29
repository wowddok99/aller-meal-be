package com.allermeal.api.account.response;

import com.allermeal.domain.meal.MealItem;
import com.allermeal.domain.risk.MealItemRisk;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record StudentMealItemResponse(
	String name, String rawText, int displayOrder, String labelingStatus,
	@Schema(nullable = true) String riskLevel, List<Integer> matchedAllergenCodes
) {
	public static StudentMealItemResponse from(MealItem item, MealItemRisk risk) {
		return new StudentMealItemResponse(item.name(), item.rawText(), item.displayOrder(),
			item.labelingStatus().name(), risk == null ? null : risk.riskLevel().name(),
			risk == null ? List.of() : risk.matchedAllergenCodes());
	}
}
