package com.allermeal.api.account.response;

import com.allermeal.application.student.StudentProfileResult;
import io.swagger.v3.oas.annotations.media.Schema;

public record StudentProfileResponse(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) StudentSchoolResponse school,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Long version
) {
	public static StudentProfileResponse from(StudentProfileResult result) {
		return new StudentProfileResponse(result.school() == null ? null : StudentSchoolResponse.from(result.school()), result.version());
	}
}
