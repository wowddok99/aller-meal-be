package com.allermeal.application.student;

import java.time.Instant;
import java.time.LocalTime;

public record StudentNotificationPreferenceResult(boolean emailEnabled, LocalTime notificationTime,
	String timezone, Instant updatedAt) {
}
