package com.allermeal.infra.notification;

import com.allermeal.application.port.out.NotificationTargetRepository;
import com.allermeal.application.port.out.command.NotificationTargetCommand;
import com.allermeal.application.port.out.result.DueNotificationPreferenceResult;
import com.allermeal.application.port.out.result.NotificationTargetSaveResult;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.user.UserId;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcNotificationTargetRepository implements NotificationTargetRepository {

	private final JdbcClient jdbcClient;

	public JdbcNotificationTargetRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	@Override
	public List<DueNotificationPreferenceResult> findDuePreferences(
		LocalDate notificationDate,
		LocalTime windowStartInclusive,
		LocalTime windowEndInclusive
	) {
		return jdbcClient.sql("""
				SELECT preference.child_id, child.user_id, child.school_id, preference.notification_time,
				       child.profile_kind, child.context_version
				FROM notification_preferences preference
				JOIN child_profiles child ON child.child_id = preference.child_id
				JOIN users account ON account.user_id = child.user_id
				WHERE preference.email_enabled = TRUE
				  AND account.status = 'ACTIVE'
				  AND account.email_verification_status = 'VERIFIED'
				  AND child.allergen_status <> 'UNSET'
				  AND (child.profile_kind = 'CHILD'
				       OR (child.profile_kind = 'SELF' AND account.usage_type = 'STUDENT'))
				  AND preference.timezone = 'Asia/Seoul'
				  AND preference.updated_at <= ((:notificationDate + preference.notification_time) AT TIME ZONE 'Asia/Seoul')
				  AND preference.notification_time <= :windowEnd
				  AND (preference.notification_time >= :windowStart OR EXISTS (
				      SELECT 1 FROM notification_targets previous
				      WHERE previous.child_id = preference.child_id
				        AND previous.notification_date = :notificationDate
				        AND previous.notification_time = preference.notification_time
				        AND previous.context_version <> child.context_version
				  ))
				  AND NOT EXISTS (
				      SELECT 1
				      FROM notification_targets target
				      WHERE target.child_id = preference.child_id
				        AND target.notification_date = :notificationDate
				        AND target.context_version = child.context_version
				        AND target.notification_time = preference.notification_time
				  )
				  AND NOT EXISTS (
				      SELECT 1 FROM notification_requests request
				      WHERE request.child_id = preference.child_id
				        AND request.notification_date = :notificationDate
				        AND request.status IN ('SENT', 'SENDING')
				  )
				ORDER BY preference.notification_time, preference.child_id
				""")
			.param("notificationDate", notificationDate)
			.param("windowStart", windowStartInclusive)
			.param("windowEnd", windowEndInclusive)
			.query((resultSet, rowNum) -> new DueNotificationPreferenceResult(
				new ChildProfileId(resultSet.getObject("child_id", UUID.class)),
				new UserId(resultSet.getObject("user_id", UUID.class)),
				new SchoolId(resultSet.getObject("school_id", UUID.class)),
				resultSet.getObject("notification_time", LocalTime.class),
				"SELF".equals(resultSet.getString("profile_kind")), resultSet.getLong("context_version")))
			.list();
	}

	@Override
	@Transactional
	public NotificationTargetSaveResult saveAll(List<NotificationTargetCommand> commands) {
		int created = 0;
		for (NotificationTargetCommand command : commands) {
			if (!isCurrent(command)) continue;
			created += jdbcClient.sql("""
					INSERT INTO notification_targets (
					    notification_target_id, child_id, user_id, school_id, notification_date,
					    notification_time, timezone, reason, risk_level, risk_version, meal_count,
					    context_version, created_at, updated_at
					)
					VALUES (
					    :targetId, :childId, :userId, :schoolId, :notificationDate,
					    :notificationTime, :timezone, :reason, :riskLevel, :riskVersion, :mealCount,
					    :contextVersion, :createdAt, :createdAt
					)
					ON CONFLICT (child_id, notification_date, context_version, notification_time) DO NOTHING
					""")
				.param("targetId", command.notificationTargetId())
				.param("childId", command.childProfileId().value())
				.param("userId", command.ownerId().value())
				.param("schoolId", command.schoolId().value())
				.param("notificationDate", command.notificationDate())
				.param("notificationTime", command.notificationTime())
				.param("timezone", command.timezone())
				.param("reason", command.reason().name())
				.param("riskLevel", command.riskLevel() == null ? null : command.riskLevel().name())
				.param("riskVersion", command.riskVersion())
				.param("mealCount", command.mealCount())
				.param("contextVersion", command.contextVersion())
				.param("createdAt", Timestamp.from(command.createdAt()))
				.update();
		}
		return new NotificationTargetSaveResult(created, commands.size() - created);
	}

	private boolean isCurrent(NotificationTargetCommand command) {
		Boolean ownerActive = jdbcClient.sql("""
			SELECT (status = 'ACTIVE' AND email_verification_status = 'VERIFIED'
			    AND (NOT :selfProfile OR usage_type = 'STUDENT'))
			FROM users WHERE user_id = :userId FOR UPDATE
			""").param("selfProfile", command.selfProfile()).param("userId", command.ownerId().value())
			.query(Boolean.class).optional().orElse(false);
		if (!ownerActive) return false;
		Boolean profileCurrent = jdbcClient.sql("""
			SELECT (school_id = :schoolId AND context_version = :contextVersion
			    AND (profile_kind = 'SELF') = :selfProfile
			    AND allergen_status <> 'UNSET')
			FROM child_profiles WHERE child_id = :childId AND user_id = :userId FOR UPDATE
			""").param("schoolId", command.schoolId().value())
			.param("contextVersion", command.contextVersion()).param("selfProfile", command.selfProfile())
			.param("childId", command.childProfileId().value()).param("userId", command.ownerId().value())
			.query(Boolean.class).optional().orElse(false);
		if (!profileCurrent) return false;
		Boolean delivered = jdbcClient.sql("""
			SELECT EXISTS (
			    SELECT 1 FROM notification_requests
			    WHERE child_id = :childId AND notification_date = :notificationDate
			      AND status IN ('SENT', 'SENDING')
			)
			""").param("childId", command.childProfileId().value())
			.param("notificationDate", command.notificationDate()).query(Boolean.class).single();
		if (delivered) return false;
		return jdbcClient.sql("""
			SELECT email_enabled AND notification_time = :notificationTime AND timezone = 'Asia/Seoul'
			FROM notification_preferences WHERE child_id = :childId
			""").param("notificationTime", command.notificationTime())
			.param("childId", command.childProfileId().value()).query(Boolean.class).optional().orElse(false);
	}
}
