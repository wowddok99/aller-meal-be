package com.allermeal.infra.child;

import com.allermeal.application.child.ChildAllergenSetupRequiredException;
import com.allermeal.application.port.out.ChildNotificationPreferenceRepository;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.child.NotificationPreference;
import com.allermeal.domain.common.EntityTimestamps;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.user.UserId;
import java.time.LocalTime;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcChildNotificationPreferenceRepository implements ChildNotificationPreferenceRepository {

	private final JdbcClient jdbcClient;

	public JdbcChildNotificationPreferenceRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	@Override
	public Optional<NotificationPreference> findByChildProfileIdAndOwnerId(ChildProfileId childProfileId, UserId ownerId) {
		return find(childProfileId, ownerId, "CHILD");
	}

	@Override
	public Optional<NotificationPreference> findByStudentProfileIdAndOwnerId(ChildProfileId studentProfileId, UserId ownerId) {
		return find(studentProfileId, ownerId, "SELF");
	}

	private Optional<NotificationPreference> find(ChildProfileId profileId, UserId ownerId, String kind) {
		return jdbcClient.sql(selectSql() + " WHERE preference.child_id = :childId AND child.user_id = :userId AND child.profile_kind = :kind")
			.param("childId", profileId.value()).param("userId", ownerId.value()).param("kind", kind).query(this::map).optional();
	}

	@Override
	@Transactional
	public Optional<NotificationPreference> upsert(UserId ownerId, NotificationPreference notificationPreference) {
		ChildProfileId childId = notificationPreference.childProfileId();
		// 알레르기 저장과 알림 켜기를 같은 자녀 행으로 직렬화합니다.
		Optional<String> allergenStatus = jdbcClient.sql("""
			SELECT allergen_status FROM child_profiles
			WHERE child_id = :childId AND user_id = :userId AND profile_kind = 'CHILD'
			FOR UPDATE
			""").param("childId", childId.value()).param("userId", ownerId.value()).query(String.class).optional();
		if (allergenStatus.isEmpty()) {
			return Optional.empty();
		}
		if (notificationPreference.emailEnabled() && allergenStatus.get().equals(StudentAllergenStatus.UNSET.name())
			&& !findByChildProfileIdAndOwnerId(childId, ownerId).map(NotificationPreference::emailEnabled).orElse(false)) {
			throw new ChildAllergenSetupRequiredException();
		}
		return upsert(ownerId, notificationPreference, "CHILD");
	}

	@Override
	@Transactional
	public Optional<NotificationPreference> upsertStudent(UserId ownerId, NotificationPreference notificationPreference) {
		return upsert(ownerId, notificationPreference, "SELF");
	}

	private Optional<NotificationPreference> upsert(UserId ownerId, NotificationPreference notificationPreference, String kind) {
		ChildProfileId profileId = notificationPreference.childProfileId();
		NotificationPreference previous = find(profileId, ownerId, kind).orElse(null);
		boolean changed = previous != null && (previous.emailEnabled() != notificationPreference.emailEnabled()
			|| !previous.notificationTime().equals(notificationPreference.notificationTime())
			|| !previous.timezone().equals(notificationPreference.timezone()));
		if (changed) {
			jdbcClient.sql("""
				UPDATE child_profiles SET context_version = context_version + 1
				WHERE child_id = :childId AND user_id = :userId AND profile_kind = :kind
				""").param("childId", profileId.value()).param("userId", ownerId.value()).param("kind", kind).update();
			jdbcClient.sql("""
				UPDATE notification_requests
				SET status = 'CANCELED', next_attempt_at = NULL, sent_at = NULL,
				    failure_code = 'STUDENT_CONTEXT_CHANGED', failure_message = NULL, updated_at = :changedAt
				WHERE child_id = :childId AND user_id = :userId AND status IN ('PENDING', 'RETRY_PENDING')
				""").param("childId", profileId.value()).param("userId", ownerId.value())
				.param("changedAt", java.sql.Timestamp.from(notificationPreference.timestamps().updatedAt())).update();
		}
		return jdbcClient.sql("""
			INSERT INTO notification_preferences (child_id, email_enabled, notification_time, timezone, created_at, updated_at)
			SELECT :childId, :emailEnabled, :notificationTime, :timezone, :createdAt, :updatedAt
			FROM child_profiles
			WHERE child_id = :childId AND user_id = :userId AND profile_kind = :kind
			ON CONFLICT (child_id) DO UPDATE
			SET email_enabled = EXCLUDED.email_enabled,
			    notification_time = EXCLUDED.notification_time,
			    timezone = EXCLUDED.timezone,
			    updated_at = EXCLUDED.updated_at
			RETURNING child_id, email_enabled, notification_time, timezone, created_at, updated_at
			""").param("childId", notificationPreference.childProfileId().value()).param("userId", ownerId.value()).param("kind", kind)
			.param("emailEnabled", notificationPreference.emailEnabled()).param("notificationTime", notificationPreference.notificationTime())
			.param("timezone", notificationPreference.timezone())
			.param("createdAt", java.sql.Timestamp.from(notificationPreference.timestamps().createdAt()))
			.param("updatedAt", java.sql.Timestamp.from(notificationPreference.timestamps().updatedAt())).query(this::map).optional();
	}

	private String selectSql() {
		return "SELECT preference.child_id, preference.email_enabled, preference.notification_time, preference.timezone, "
			+ "preference.created_at, preference.updated_at FROM notification_preferences preference "
			+ "JOIN child_profiles child ON child.child_id = preference.child_id";
	}

	private NotificationPreference map(java.sql.ResultSet resultSet, int rowNum) throws java.sql.SQLException {
		return NotificationPreference.create(new ChildProfileId(resultSet.getObject("child_id", java.util.UUID.class)),
			resultSet.getBoolean("email_enabled"), resultSet.getObject("notification_time", LocalTime.class),
			resultSet.getString("timezone"), new EntityTimestamps(resultSet.getTimestamp("created_at").toInstant(),
				resultSet.getTimestamp("updated_at").toInstant()));
	}
}
