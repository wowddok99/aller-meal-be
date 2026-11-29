package com.allermeal.api.account.response;

import com.allermeal.domain.school.School;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public record StudentSchoolResponse(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String region,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) String address
) {
	public static StudentSchoolResponse from(School school) {
		return new StudentSchoolResponse(school.id().value(), school.name(), school.region(), school.address());
	}
}
