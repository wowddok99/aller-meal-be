package com.allermeal.api.child.response;

import com.allermeal.application.child.ChildAllergenResult;
import com.allermeal.domain.student.StudentAllergenStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

public record ChildAllergenResponse(
	UUID childId,
	List<Integer> allergenCodes,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) StudentAllergenStatus status
) {

	public ChildAllergenResponse {
		allergenCodes = List.copyOf(allergenCodes);
	}

	public static ChildAllergenResponse from(ChildAllergenResult result) {
		return new ChildAllergenResponse(result.childProfileId().value(), result.allergenCodes(), result.status());
	}
}
