package com.allermeal.api.child.request;

import com.allermeal.domain.student.StudentAllergenStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record ReplaceChildAllergensRequest(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<Integer> allergenCodes,
	@Schema(allowableValues = {"NONE", "SET"}, description = "생략하면 알레르기 코드 목록을 기준으로 결정합니다.")
	StudentAllergenStatus status
) {
}
