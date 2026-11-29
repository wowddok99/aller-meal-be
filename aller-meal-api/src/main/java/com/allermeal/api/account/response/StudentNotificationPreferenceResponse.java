package com.allermeal.api.account.response;

import com.allermeal.application.student.StudentNotificationPreferenceResult;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.time.format.DateTimeFormatter;

public record StudentNotificationPreferenceResponse(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean emailEnabled,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, pattern = "^[0-9]{2}:[0-9]{2}:[0-9]{2}$") String notificationTime,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "Asia/Seoul") String timezone,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true) Instant updatedAt) {
	private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

	public static StudentNotificationPreferenceResponse from(StudentNotificationPreferenceResult result) {
		return new StudentNotificationPreferenceResponse(result.emailEnabled(),
			result.notificationTime().format(TIME_FORMAT), result.timezone(), result.updatedAt());
	}
}
