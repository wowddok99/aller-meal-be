package com.allermeal.api.account.request;

import com.allermeal.domain.student.StudentAllergenStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record StudentAllergenUpdateRequest(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) StudentAllergenStatus status,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Integer> allergenCodes
) {
}
