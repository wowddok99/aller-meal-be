package com.allermeal.infra.notification;

import com.allermeal.application.port.out.NotificationMailContextRepository;
import com.allermeal.application.port.out.result.NotificationMailContextResult;
import com.allermeal.application.port.out.result.PendingNotificationTargetResult;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.notification.NotificationReason;
import com.allermeal.domain.notification.NotificationRequest;
import com.allermeal.domain.risk.MealRiskLevel;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.user.UserId;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcNotificationMailContextRepository implements NotificationMailContextRepository {

	private final JdbcClient jdbc;

	public JdbcNotificationMailContextRepository(JdbcClient jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	@Transactional(propagation = Propagation.MANDATORY)
	public Optional<NotificationMailContextResult> findForDelivery(NotificationRequest request) {
		// PostgreSQL JOIN 실행계획에 잠금 순서를 맡기지 않는다. request 행 잠금은 이 조회 뒤 획득한다.
		OwnerSnapshot owner = jdbc.sql("""
			SELECT status, email_verification_status, usage_type FROM users
			WHERE user_id = :ownerId FOR UPDATE
			""").param("ownerId", request.ownerId().value())
			.query((rs, row) -> new OwnerSnapshot(rs.getString("status"),
				rs.getString("email_verification_status"), rs.getString("usage_type")))
			.optional().orElse(null);
		if (owner == null || !"ACTIVE".equals(owner.status()) || !"VERIFIED".equals(owner.verificationStatus()))
			return Optional.empty();
		ChildSnapshot child = jdbc.sql("""
			SELECT school_id, name, profile_kind, allergen_status, context_version FROM child_profiles
			WHERE child_id = :childId AND user_id = :ownerId FOR SHARE
			""").param("childId", request.childProfileId().value()).param("ownerId", request.ownerId().value())
			.query((rs, row) -> new ChildSnapshot(new SchoolId(rs.getObject("school_id", UUID.class)),
				rs.getString("name"), "SELF".equals(rs.getString("profile_kind")),
				rs.getString("allergen_status"), rs.getLong("context_version")))
			.optional().orElse(null);
		if (child == null || "UNSET".equals(child.allergenStatus())
			|| (child.selfProfile() && !"STUDENT".equals(owner.usageType())))
			return Optional.empty();
		PendingNotificationTargetResult target = jdbc.sql("""
			SELECT notification_target_id, child_id, user_id, notification_date, reason, risk_level, risk_version, meal_count
			FROM notification_targets
			WHERE notification_target_id = :targetId AND child_id = :childId AND user_id = :ownerId
			  AND notification_date = :notificationDate AND school_id = :schoolId
			  AND context_version = :contextVersion
			FOR SHARE
			""")
			.param("targetId", request.notificationTargetId()).param("childId", request.childProfileId().value())
			.param("ownerId", request.ownerId().value()).param("notificationDate", request.notificationDate())
			.param("schoolId", child.schoolId().value()).param("contextVersion", child.contextVersion())
			.query((rs, row) -> new PendingNotificationTargetResult(
				rs.getObject("notification_target_id", UUID.class), new ChildProfileId(rs.getObject("child_id", UUID.class)),
				new UserId(rs.getObject("user_id", UUID.class)), rs.getObject("notification_date", LocalDate.class),
				NotificationReason.valueOf(rs.getString("reason")),
				rs.getString("risk_level") == null ? null : MealRiskLevel.valueOf(rs.getString("risk_level")),
				rs.getString("risk_version"), rs.getInt("meal_count")))
			.optional().orElse(null);
		if (target == null) return Optional.empty();
		Boolean enabled = jdbc.sql("""
			SELECT email_enabled AND timezone = 'Asia/Seoul'
			    AND notification_time = (SELECT notification_time FROM notification_targets WHERE notification_target_id = :targetId)
			FROM notification_preferences WHERE child_id = :childId FOR SHARE
			""").param("targetId", request.notificationTargetId())
			.param("childId", request.childProfileId().value()).query(Boolean.class).optional().orElse(false);
		if (!enabled) return Optional.empty();
		return jdbc.sql("SELECT name FROM schools WHERE school_id = :schoolId FOR SHARE")
			.param("schoolId", child.schoolId().value()).query(String.class).optional()
			.map(schoolName -> new NotificationMailContextResult(target, child.schoolId(), child.name(),
				schoolName, child.selfProfile()));
	}

	private record OwnerSnapshot(String status, String verificationStatus, String usageType) { }
	private record ChildSnapshot(SchoolId schoolId, String name, boolean selfProfile,
		String allergenStatus, long contextVersion) { }
}
