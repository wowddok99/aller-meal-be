package com.allermeal.application.student;

import com.allermeal.application.port.out.ChildNotificationPreferenceRepository;
import com.allermeal.application.port.out.NotificationRequestRepository;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.child.NotificationPreference;
import com.allermeal.domain.common.EntityTimestamps;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.user.UserId;
import java.time.Clock;
import java.time.LocalTime;
import org.springframework.transaction.annotation.Transactional;

public class StudentNotificationPreferenceService {
	private static final LocalTime DEFAULT_TIME = LocalTime.of(8, 30);
	private final StudentProfileService profiles;
	private final ChildNotificationPreferenceRepository preferences;
	private final NotificationRequestRepository notifications;
	private final Clock clock;

	public StudentNotificationPreferenceService(StudentProfileService profiles,
		ChildNotificationPreferenceRepository preferences, NotificationRequestRepository notifications, Clock clock) {
		this.profiles = profiles;
		this.preferences = preferences;
		this.notifications = notifications;
		this.clock = clock;
	}

	@Transactional
	public StudentNotificationPreferenceResult find(UserId ownerId, long sessionVersion) {
		StudentProfile profile = profiles.findSaved(ownerId, sessionVersion);
		return preferences.findByStudentProfileIdAndOwnerId(new ChildProfileId(profile.id()), ownerId)
			.map(this::result).orElse(new StudentNotificationPreferenceResult(false, DEFAULT_TIME,
				NotificationPreference.SUPPORTED_TIMEZONE, null));
	}

	@Transactional
	public StudentNotificationPreferenceResult update(UserId ownerId, long sessionVersion,
		Boolean emailEnabled, LocalTime notificationTime, String timezone) {
		StudentProfile profile = profiles.lockSaved(ownerId, sessionVersion);
		if (emailEnabled == null || notificationTime == null || timezone == null)
			throw new InvalidStudentNotificationPreferenceRequestException();
		try {
			NotificationPreference current = preferences.findByStudentProfileIdAndOwnerId(
				new ChildProfileId(profile.id()), ownerId).orElse(null);
			NotificationPreference preference = NotificationPreference.create(new ChildProfileId(profile.id()),
				emailEnabled, notificationTime, timezone, EntityTimestamps.createdAt(clock.instant()));
			if (emailEnabled && profile.allergenStatus() == StudentAllergenStatus.UNSET
				&& (current == null || !current.emailEnabled())) {
				throw new StudentAllergenSetupRequiredException();
			}
			NotificationPreference saved = preferences.upsertStudent(ownerId, preference)
				.orElseThrow(StudentSchoolNotSetException::new);
			if (current != null && (current.emailEnabled() != saved.emailEnabled()
				|| !current.notificationTime().equals(saved.notificationTime())))
				notifications.cancelPendingForStudentProfile(ownerId, new ChildProfileId(profile.id()), clock.instant());
			return result(saved);
		} catch (IllegalArgumentException exception) {
			throw new InvalidStudentNotificationPreferenceRequestException();
		}
	}

	private StudentNotificationPreferenceResult result(NotificationPreference preference) {
		return new StudentNotificationPreferenceResult(preference.emailEnabled(), preference.notificationTime(),
			preference.timezone(), preference.timestamps().updatedAt());
	}
}
