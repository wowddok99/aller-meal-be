package com.allermeal.infra.notification;

import com.allermeal.application.admin.AdminFailedNotificationItemResult;
import com.allermeal.application.admin.AdminFailedNotificationPageResult;
import com.allermeal.application.admin.AdminNotificationRequestItemResult;
import com.allermeal.application.admin.AdminNotificationRequestPageResult;
import com.allermeal.application.admin.AdminNotificationRequestQuery;
import com.allermeal.application.notification.NotificationHistoryItemResult;
import com.allermeal.application.notification.NotificationHistoryResult;
import com.allermeal.application.port.out.NotificationRequestRepository;
import com.allermeal.application.port.out.result.NotificationRequestSaveResult;
import com.allermeal.application.port.out.result.PendingNotificationTargetResult;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.common.EntityTimestamps;
import com.allermeal.domain.notification.NotificationChannel;
import com.allermeal.domain.notification.NotificationId;
import com.allermeal.domain.notification.NotificationReason;
import com.allermeal.domain.notification.NotificationRequest;
import com.allermeal.domain.notification.NotificationStatus;
import com.allermeal.domain.risk.MealRiskLevel;
import com.allermeal.domain.user.UserId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcNotificationRequestRepository implements NotificationRequestRepository {

	private final JdbcClient jdbcClient;

	public JdbcNotificationRequestRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	@Override
	public List<PendingNotificationTargetResult> findPendingTargets(int limit) {
		if (limit < 1 || limit > 500) {
			throw new IllegalArgumentException("알림 대상 조회 limit은 1 이상 500 이하여야 합니다.");
		}
		return jdbcClient.sql("""
				SELECT target.notification_target_id, target.child_id, target.user_id, target.notification_date,
				       target.reason, target.risk_level, target.risk_version, target.meal_count
				FROM notification_targets target
				JOIN users account ON account.user_id = target.user_id
				JOIN child_profiles profile ON profile.child_id = target.child_id AND profile.user_id = target.user_id
				JOIN notification_preferences preference ON preference.child_id = target.child_id
				WHERE NOT EXISTS (
				    SELECT 1
				    FROM notification_requests request
				    WHERE request.notification_target_id = target.notification_target_id
				)
				  AND account.status = 'ACTIVE'
				  AND account.email_verification_status = 'VERIFIED'
				  AND preference.email_enabled = TRUE
				  AND preference.timezone = 'Asia/Seoul'
				  AND preference.notification_time = target.notification_time
				  AND profile.school_id = target.school_id
				  AND profile.context_version = target.context_version
				  AND profile.allergen_status <> 'UNSET'
				  AND (profile.profile_kind = 'CHILD'
				       OR (profile.profile_kind = 'SELF'
				           AND account.usage_type = 'STUDENT'))
				ORDER BY target.created_at, target.notification_target_id
				LIMIT :limit
				""")
			.param("limit", limit)
			.query(this::mapTarget)
			.list();
	}

	@Override
	@Transactional
	public NotificationRequestSaveResult saveCorrectionAware(NotificationRequest request) {
		if (!isCurrentTarget(request)) return NotificationRequestSaveResult.duplicate();
		Optional<NotificationRequest> latest = findLatestByCorrectionKey(request.correctionKey());
		if (latest.map(existing -> existing.dedupKey().equals(request.dedupKey())).orElse(false)) {
			return NotificationRequestSaveResult.duplicate();
		}

		NotificationRequest toSave = request;
		if (latest.isPresent()) {
			NotificationRequest superseded = latest.get();
			int canceled = superseded.isActive() ? cancelActiveSuperseded(superseded, request) : 0;
			toSave = new NotificationRequest(
				request.id(),
				request.notificationTargetId(),
				request.childProfileId(),
				request.ownerId(),
				request.notificationDate(),
				request.channel(),
				request.reason(),
				request.dedupKey(),
				request.correctionKey(),
				request.contentVersion(),
				true,
				superseded.id(),
				request.status(),
				request.attemptCount(),
				request.maxAttempts(),
				request.nextAttemptAt(),
				request.sentAt(),
				request.failureCode(),
				request.failureMessage(),
				request.timestamps());
			return insert(toSave, canceled);
		}
		return insert(toSave, 0);
	}

	private boolean isCurrentTarget(NotificationRequest request) {
		OwnerState owner = jdbcClient.sql("""
			SELECT status, email_verification_status, usage_type FROM users
			WHERE user_id = :userId FOR UPDATE
			""").param("userId", request.ownerId().value())
			.query((rs, row) -> new OwnerState(rs.getString("status"), rs.getString("email_verification_status"),
				rs.getString("usage_type"))).optional().orElse(null);
		if (owner == null || !"ACTIVE".equals(owner.status()) || !"VERIFIED".equals(owner.emailVerificationStatus()))
			return false;
		ProfileState profile = jdbcClient.sql("""
			SELECT school_id, context_version, profile_kind, allergen_status FROM child_profiles
			WHERE child_id = :childId AND user_id = :userId FOR UPDATE
			""").param("childId", request.childProfileId().value()).param("userId", request.ownerId().value())
			.query((rs, row) -> new ProfileState(rs.getObject("school_id", UUID.class),
				rs.getLong("context_version"), rs.getString("profile_kind"), rs.getString("allergen_status")))
			.optional().orElse(null);
		if (profile == null || "UNSET".equals(profile.allergenStatus())
			|| ("SELF".equals(profile.kind()) && !"STUDENT".equals(owner.usageType()))) return false;
		TargetState target = jdbcClient.sql("""
			SELECT school_id, context_version, notification_time FROM notification_targets
			WHERE notification_target_id = :targetId AND child_id = :childId
			  AND user_id = :userId AND notification_date = :notificationDate FOR UPDATE
			""").param("targetId", request.notificationTargetId())
			.param("childId", request.childProfileId().value()).param("userId", request.ownerId().value())
			.param("notificationDate", request.notificationDate())
			.query((rs, row) -> new TargetState(rs.getObject("school_id", UUID.class),
				rs.getLong("context_version"), rs.getObject("notification_time", java.time.LocalTime.class)))
			.optional().orElse(null);
		if (target == null || !target.schoolId().equals(profile.schoolId())
			|| target.contextVersion() != profile.contextVersion()) return false;
		return jdbcClient.sql("""
			SELECT email_enabled AND timezone = 'Asia/Seoul' AND notification_time = :notificationTime
			FROM notification_preferences WHERE child_id = :childId
			""").param("notificationTime", target.notificationTime())
			.param("childId", request.childProfileId().value())
			.query(Boolean.class).optional().orElse(false);
	}

	private record OwnerState(String status, String emailVerificationStatus, String usageType) { }
	private record ProfileState(UUID schoolId, long contextVersion, String kind, String allergenStatus) { }
	private record TargetState(UUID schoolId, long contextVersion, java.time.LocalTime notificationTime) { }

	@Override
	public Optional<NotificationRequest> findById(NotificationId notificationId) {
		return jdbcClient.sql("""
				SELECT notification_id, notification_target_id, child_id, user_id, notification_date,
				       channel, reason, dedup_key, correction_key, content_version, is_correction,
				       supersedes_notification_id, status, attempt_count, max_attempts, next_attempt_at,
				       sent_at, failure_code, failure_message, created_at, updated_at
				FROM notification_requests
				WHERE notification_id = :notificationId
				""")
			.param("notificationId", notificationId.value())
			.query(this::mapRequest)
			.optional();
	}

	@Override
	public Optional<NotificationRequest> startSendingIfOwnerActive(
		NotificationStatus expectedStatus,
		NotificationRequest request
	) {
		return jdbcClient.sql("""
				WITH owner_account AS (
				    SELECT status
				    FROM users
				    WHERE user_id = :userId
				    FOR UPDATE
				),
				updated AS (
				    UPDATE notification_requests
				    SET status = CASE WHEN (SELECT status FROM owner_account) = 'ACTIVE'
				                      THEN :status ELSE 'CANCELED' END,
				        attempt_count = CASE WHEN (SELECT status FROM owner_account) = 'ACTIVE'
				                             THEN :attemptCount ELSE attempt_count END,
				        next_attempt_at = CASE WHEN (SELECT status FROM owner_account) = 'ACTIVE'
				                               THEN CAST(:nextAttemptAt AS timestamptz) ELSE NULL END,
				        sent_at = CASE WHEN (SELECT status FROM owner_account) = 'ACTIVE'
				                  THEN CAST(:sentAt AS timestamptz) ELSE NULL END,
				        failure_code = CASE
				            WHEN (SELECT status FROM owner_account) = 'ACTIVE' THEN :failureCode
				            WHEN (SELECT status FROM owner_account) = 'SUSPENDED' THEN 'OWNER_ACCESS_RESTRICTED'
				            ELSE 'PERSONAL_DATA_MASKED'
				        END,
				        failure_message = CASE WHEN (SELECT status FROM owner_account) = 'ACTIVE'
				                               THEN :failureMessage ELSE NULL END,
				        updated_at = :updatedAt
				    WHERE notification_id = :notificationId
				      AND status = :expectedStatus
				      AND EXISTS (SELECT 1 FROM owner_account)
				    RETURNING notification_id, notification_target_id, child_id, user_id, notification_date,
				              channel, reason, dedup_key, correction_key, content_version, is_correction,
				              supersedes_notification_id, status, attempt_count, max_attempts, next_attempt_at,
				              sent_at, failure_code, failure_message, created_at, updated_at
				)
				SELECT notification_id, notification_target_id, child_id, user_id, notification_date,
				       channel, reason, dedup_key, correction_key, content_version, is_correction,
				       supersedes_notification_id, status, attempt_count, max_attempts, next_attempt_at,
				       sent_at, failure_code, failure_message, created_at, updated_at
				FROM updated
				""")
			.param("status", request.status().name())
			.param("attemptCount", request.attemptCount())
			.param("nextAttemptAt", request.nextAttemptAt() == null ? null : Timestamp.from(request.nextAttemptAt()))
			.param("sentAt", request.sentAt() == null ? null : Timestamp.from(request.sentAt()))
			.param("failureCode", request.failureCode())
			.param("failureMessage", request.failureMessage())
			.param("updatedAt", Timestamp.from(request.timestamps().updatedAt()))
			.param("notificationId", request.id().value())
			.param("userId", request.ownerId().value())
			.param("expectedStatus", expectedStatus.name())
			.query(this::mapRequest)
			.optional();
	}

	@Override
	public int cancelPendingAndRetryForSuspendedOwner(UserId ownerId, Instant canceledAt) {
		return jdbcClient.sql("""
				UPDATE notification_requests request
				SET status = 'CANCELED',
				    next_attempt_at = NULL,
				    sent_at = NULL,
				    failure_code = 'OWNER_ACCESS_RESTRICTED',
				    failure_message = NULL,
				    updated_at = :canceledAt
				FROM users account
				WHERE request.user_id = :userId
				  AND account.user_id = request.user_id
				  AND account.status = 'SUSPENDED'
				  AND request.status IN ('PENDING', 'RETRY_PENDING')
				""")
			.param("userId", ownerId.value())
			.param("canceledAt", Timestamp.from(canceledAt))
			.update();
	}

	@Override
	public int cancelPendingForStudentProfile(UserId ownerId, ChildProfileId studentProfileId, Instant canceledAt) {
		return jdbcClient.sql("""
			UPDATE notification_requests
			SET status = 'CANCELED', next_attempt_at = NULL, sent_at = NULL,
			    failure_code = 'STUDENT_CONTEXT_CHANGED', failure_message = NULL, updated_at = :canceledAt
			WHERE user_id = :userId AND child_id = :childId
			  AND status IN ('PENDING', 'RETRY_PENDING')
			""").param("userId", ownerId.value()).param("childId", studentProfileId.value())
			.param("canceledAt", Timestamp.from(canceledAt)).update();
	}

	@Override
	public NotificationRequest save(NotificationStatus expectedStatus, NotificationRequest request) {
		int rows = jdbcClient.sql("""
				UPDATE notification_requests
				SET status = :status,
				    attempt_count = :attemptCount,
				    next_attempt_at = :nextAttemptAt,
				    sent_at = :sentAt,
				    failure_code = :failureCode,
				    failure_message = :failureMessage,
				    updated_at = :updatedAt
				WHERE notification_id = :notificationId AND status = :expectedStatus
				""")
			.param("status", request.status().name())
			.param("attemptCount", request.attemptCount())
			.param("nextAttemptAt", request.nextAttemptAt() == null ? null : Timestamp.from(request.nextAttemptAt()))
			.param("sentAt", request.sentAt() == null ? null : Timestamp.from(request.sentAt()))
			.param("failureCode", request.failureCode())
			.param("failureMessage", request.failureMessage())
			.param("updatedAt", Timestamp.from(request.timestamps().updatedAt()))
			.param("notificationId", request.id().value())
			.param("expectedStatus", expectedStatus.name())
			.update();
		if (rows != 1) {
			throw new IllegalStateException("알림 요청 상태 전이에 실패했습니다.");
		}
		return findById(request.id()).orElseThrow();
	}

	@Override
	public NotificationHistoryResult findHistoryByChild(
		UserId ownerId,
		ChildProfileId childProfileId,
		int page,
		int pageSize
	) {
		return findHistory(ownerId, childProfileId, page, pageSize, "CHILD");
	}

	@Override
	public NotificationHistoryResult findHistoryByStudent(UserId ownerId, ChildProfileId studentProfileId,
		int page, int pageSize) {
		return findHistory(ownerId, studentProfileId, page, pageSize, "SELF");
	}

	private NotificationHistoryResult findHistory(UserId ownerId, ChildProfileId profileId,
		int page, int pageSize, String kind) {
		int offset = offset(page, pageSize);
		long totalCount = jdbcClient.sql("""
				SELECT count(*)
				FROM notification_requests request
				JOIN child_profiles profile ON profile.child_id = request.child_id
				WHERE request.user_id = :ownerId AND request.child_id = :childId AND profile.profile_kind = :kind
				""")
			.param("ownerId", ownerId.value())
			.param("childId", profileId.value()).param("kind", kind)
			.query(Long.class)
			.single();
		List<NotificationHistoryItemResult> notifications = jdbcClient.sql("""
				SELECT request.notification_id, request.notification_date, request.channel, request.reason,
				       request.status, request.attempt_count, request.sent_at, request.failure_code,
				       request.created_at, request.updated_at
				FROM notification_requests request
				JOIN child_profiles profile ON profile.child_id = request.child_id
				WHERE request.user_id = :ownerId AND request.child_id = :childId AND profile.profile_kind = :kind
				ORDER BY request.notification_date DESC, request.created_at DESC, request.notification_id DESC
				LIMIT :limit OFFSET :offset
				""")
			.param("ownerId", ownerId.value())
			.param("childId", profileId.value()).param("kind", kind)
			.param("limit", pageSize)
			.param("offset", offset)
			.query(this::mapHistoryItem)
			.list();
		return new NotificationHistoryResult(notifications, page, pageSize, Math.toIntExact(totalCount));
	}

	@Override
	public AdminFailedNotificationPageResult findFailed(int page, int pageSize) {
		int offset = offset(page, pageSize);
		long totalCount = jdbcClient.sql("""
				SELECT count(*)
				FROM notification_requests
				WHERE status = 'FAILED'
				""")
			.query(Long.class)
			.single();
		List<AdminFailedNotificationItemResult> notifications = jdbcClient.sql("""
				SELECT notification_id, notification_target_id, child_id, user_id, notification_date,
				       channel, reason, status, attempt_count, max_attempts, failure_code,
				       failure_message, created_at, updated_at
				FROM notification_requests
				WHERE status = 'FAILED'
				ORDER BY updated_at DESC, notification_id DESC
				LIMIT :limit OFFSET :offset
				""")
			.param("limit", pageSize)
			.param("offset", offset)
			.query(this::mapFailedNotification)
			.list();
		return new AdminFailedNotificationPageResult(notifications, page, pageSize, totalCount);
	}

	@Override
	public AdminNotificationRequestPageResult findAdminPage(AdminNotificationRequestQuery query) {
		int offset = offset(query.page(), query.pageSize());
		String predicate = adminPredicate(query);
		Map<String, Object> parameters = adminParameters(query);
		long totalCount = jdbcClient.sql("SELECT count(*) FROM notification_requests WHERE " + predicate)
			.params(parameters).query(Long.class).single();
		List<AdminNotificationRequestItemResult> items = jdbcClient.sql("""
				SELECT notification_id, notification_target_id, child_id, user_id, notification_date, channel, reason,
				       status, attempt_count, max_attempts, next_attempt_at, sent_at, failure_code, failure_message,
				       created_at, updated_at
				FROM notification_requests WHERE""" + " " + predicate + " " + """
				ORDER BY updated_at DESC, notification_id DESC LIMIT :limit OFFSET :offset
				""").params(parameters).param("limit", query.pageSize()).param("offset", offset)
			.query(this::mapAdminNotification).list();
		return new AdminNotificationRequestPageResult(items, query.page(), query.pageSize(), totalCount);
	}

	private String adminPredicate(AdminNotificationRequestQuery query) {
		StringBuilder predicate = new StringBuilder("1 = 1");
		if (query.status() != null) predicate.append(" AND status = :status");
		if (query.channel() != null) predicate.append(" AND channel = :channel");
		if (query.reason() != null) predicate.append(" AND reason = :reason");
		if (query.query() != null) predicate.append(" AND CAST(notification_id AS text) = :query");
		return predicate.toString();
	}

	private Map<String, Object> adminParameters(AdminNotificationRequestQuery query) {
		Map<String, Object> parameters = new java.util.HashMap<>();
		if (query.status() != null) parameters.put("status", query.status().name());
		if (query.channel() != null) parameters.put("channel", query.channel().name());
		if (query.reason() != null) parameters.put("reason", query.reason().name());
		if (query.query() != null) parameters.put("query", query.query());
		return parameters;
	}

	private AdminNotificationRequestItemResult mapAdminNotification(ResultSet resultSet, int rowNum) throws SQLException {
		OffsetDateTime nextAttemptAt = resultSet.getObject("next_attempt_at", OffsetDateTime.class);
		OffsetDateTime sentAt = resultSet.getObject("sent_at", OffsetDateTime.class);
		return new AdminNotificationRequestItemResult(
			new NotificationId(resultSet.getObject("notification_id", UUID.class)),
			resultSet.getObject("notification_target_id", UUID.class),
			new ChildProfileId(resultSet.getObject("child_id", UUID.class)), new UserId(resultSet.getObject("user_id", UUID.class)),
			resultSet.getObject("notification_date", java.time.LocalDate.class),
			NotificationChannel.valueOf(resultSet.getString("channel")), NotificationReason.valueOf(resultSet.getString("reason")),
			NotificationStatus.valueOf(resultSet.getString("status")), resultSet.getInt("attempt_count"), resultSet.getInt("max_attempts"),
			nextAttemptAt == null ? null : nextAttemptAt.toInstant(), sentAt == null ? null : sentAt.toInstant(),
			resultSet.getString("failure_code"), resultSet.getString("failure_message"),
			resultSet.getObject("created_at", OffsetDateTime.class).toInstant(), resultSet.getObject("updated_at", OffsetDateTime.class).toInstant());
	}

	private int offset(int page, int pageSize) {
		try {
			return Math.multiplyExact(page - 1, pageSize);
		} catch (ArithmeticException exception) {
			throw new IllegalArgumentException("알림 이력 페이지 offset이 허용 범위를 초과했습니다.", exception);
		}
	}

	private NotificationRequestSaveResult insert(NotificationRequest request, int canceledSupersededCount) {
		int created = jdbcClient.sql("""
				INSERT INTO notification_requests (
				    notification_id, notification_target_id, child_id, user_id, notification_date,
				    channel, reason, dedup_key, correction_key, content_version, is_correction,
				    supersedes_notification_id, status, attempt_count, max_attempts, next_attempt_at,
				    sent_at, failure_code, failure_message, created_at, updated_at
				)
				VALUES (
				    :notificationId, :targetId, :childId, :userId, :notificationDate,
				    :channel, :reason, :dedupKey, :correctionKey, :contentVersion, :correction,
				    :supersedesNotificationId, :status, :attemptCount, :maxAttempts, :nextAttemptAt,
				    :sentAt, :failureCode, :failureMessage, :createdAt, :updatedAt
				)
				ON CONFLICT (dedup_key) DO NOTHING
				""")
			.param("notificationId", request.id().value())
			.param("targetId", request.notificationTargetId())
			.param("childId", request.childProfileId().value())
			.param("userId", request.ownerId().value())
			.param("notificationDate", request.notificationDate())
			.param("channel", request.channel().name())
			.param("reason", request.reason().name())
			.param("dedupKey", request.dedupKey())
			.param("correctionKey", request.correctionKey())
			.param("contentVersion", request.contentVersion())
			.param("correction", request.correction())
			.param("supersedesNotificationId", request.supersedesNotificationId() == null
				? null : request.supersedesNotificationId().value())
			.param("status", request.status().name())
			.param("attemptCount", request.attemptCount())
			.param("maxAttempts", request.maxAttempts())
			.param("nextAttemptAt", request.nextAttemptAt() == null ? null : Timestamp.from(request.nextAttemptAt()))
			.param("sentAt", request.sentAt() == null ? null : Timestamp.from(request.sentAt()))
			.param("failureCode", request.failureCode())
			.param("failureMessage", request.failureMessage())
			.param("createdAt", Timestamp.from(request.timestamps().createdAt()))
			.param("updatedAt", Timestamp.from(request.timestamps().updatedAt()))
			.update();
		if (created == 0) {
			return NotificationRequestSaveResult.duplicate();
		}
		if (created != 1) {
			throw new IllegalStateException("알림 요청 저장에 실패했습니다.");
		}
		return new NotificationRequestSaveResult(
			true, request.correction(), canceledSupersededCount, request);
	}

	private int cancelActiveSuperseded(NotificationRequest superseded, NotificationRequest nextRequest) {
		NotificationRequest canceled = superseded.cancelAsSuperseded(nextRequest.timestamps().createdAt());
		return jdbcClient.sql("""
				UPDATE notification_requests
				SET status = :status,
				    next_attempt_at = NULL,
				    failure_code = :failureCode,
				    failure_message = :failureMessage,
				    updated_at = :updatedAt
				WHERE notification_id = :notificationId
				  AND status IN ('PENDING', 'SENDING', 'RETRY_PENDING')
				  AND dedup_key <> :nextDedupKey
				""")
			.param("status", canceled.status().name())
			.param("failureCode", canceled.failureCode())
			.param("failureMessage", canceled.failureMessage())
			.param("updatedAt", Timestamp.from(canceled.timestamps().updatedAt()))
			.param("notificationId", canceled.id().value())
			.param("nextDedupKey", nextRequest.dedupKey())
			.update();
	}

	private Optional<NotificationRequest> findLatestByCorrectionKey(String correctionKey) {
		return jdbcClient.sql("""
				SELECT notification_id, notification_target_id, child_id, user_id, notification_date,
				       channel, reason, dedup_key, correction_key, content_version, is_correction,
				       supersedes_notification_id, status, attempt_count, max_attempts, next_attempt_at,
				       sent_at, failure_code, failure_message, created_at, updated_at
				FROM notification_requests
				WHERE correction_key = :correctionKey
				ORDER BY updated_at DESC, notification_id DESC
				LIMIT 1
				""")
			.param("correctionKey", correctionKey)
			.query(this::mapRequest)
			.optional();
	}

	private PendingNotificationTargetResult mapTarget(ResultSet resultSet, int rowNum) throws SQLException {
		String riskLevel = resultSet.getString("risk_level");
		return new PendingNotificationTargetResult(
			resultSet.getObject("notification_target_id", UUID.class),
			new ChildProfileId(resultSet.getObject("child_id", UUID.class)),
			new UserId(resultSet.getObject("user_id", UUID.class)),
			resultSet.getObject("notification_date", java.time.LocalDate.class),
			NotificationReason.valueOf(resultSet.getString("reason")),
			riskLevel == null ? null : MealRiskLevel.valueOf(riskLevel),
			resultSet.getString("risk_version"),
			resultSet.getInt("meal_count"));
	}

	private NotificationRequest mapRequest(ResultSet resultSet, int rowNum) throws SQLException {
		UUID supersedesId = resultSet.getObject("supersedes_notification_id", UUID.class);
		OffsetDateTime nextAttemptAt = resultSet.getObject("next_attempt_at", OffsetDateTime.class);
		OffsetDateTime sentAt = resultSet.getObject("sent_at", OffsetDateTime.class);
		return new NotificationRequest(
			new NotificationId(resultSet.getObject("notification_id", UUID.class)),
			resultSet.getObject("notification_target_id", UUID.class),
			new ChildProfileId(resultSet.getObject("child_id", UUID.class)),
			new UserId(resultSet.getObject("user_id", UUID.class)),
			resultSet.getObject("notification_date", java.time.LocalDate.class),
			NotificationChannel.valueOf(resultSet.getString("channel")),
			NotificationReason.valueOf(resultSet.getString("reason")),
			resultSet.getString("dedup_key"),
			resultSet.getString("correction_key"),
			resultSet.getString("content_version"),
			resultSet.getBoolean("is_correction"),
			supersedesId == null ? null : new NotificationId(supersedesId),
			NotificationStatus.valueOf(resultSet.getString("status")),
			resultSet.getInt("attempt_count"),
			resultSet.getInt("max_attempts"),
			nextAttemptAt == null ? null : nextAttemptAt.toInstant(),
			sentAt == null ? null : sentAt.toInstant(),
			resultSet.getString("failure_code"),
			resultSet.getString("failure_message"),
			new EntityTimestamps(
				resultSet.getObject("created_at", OffsetDateTime.class).toInstant(),
				resultSet.getObject("updated_at", OffsetDateTime.class).toInstant()));
	}

	private NotificationHistoryItemResult mapHistoryItem(ResultSet resultSet, int rowNum) throws SQLException {
		OffsetDateTime sentAt = resultSet.getObject("sent_at", OffsetDateTime.class);
		return new NotificationHistoryItemResult(
			new NotificationId(resultSet.getObject("notification_id", UUID.class)),
			resultSet.getObject("notification_date", java.time.LocalDate.class),
			NotificationChannel.valueOf(resultSet.getString("channel")),
			NotificationReason.valueOf(resultSet.getString("reason")),
			NotificationStatus.valueOf(resultSet.getString("status")),
			resultSet.getInt("attempt_count"),
			sentAt == null ? null : sentAt.toInstant(),
			resultSet.getString("failure_code"),
			resultSet.getObject("created_at", OffsetDateTime.class).toInstant(),
			resultSet.getObject("updated_at", OffsetDateTime.class).toInstant());
	}

	private AdminFailedNotificationItemResult mapFailedNotification(ResultSet resultSet, int rowNum) throws SQLException {
		return new AdminFailedNotificationItemResult(
			new NotificationId(resultSet.getObject("notification_id", UUID.class)),
			resultSet.getObject("notification_target_id", UUID.class),
			new ChildProfileId(resultSet.getObject("child_id", UUID.class)),
			new UserId(resultSet.getObject("user_id", UUID.class)),
			resultSet.getObject("notification_date", java.time.LocalDate.class),
			NotificationChannel.valueOf(resultSet.getString("channel")),
			NotificationReason.valueOf(resultSet.getString("reason")),
			NotificationStatus.valueOf(resultSet.getString("status")),
			resultSet.getInt("attempt_count"),
			resultSet.getInt("max_attempts"),
			resultSet.getString("failure_code"),
			resultSet.getString("failure_message"),
			resultSet.getObject("created_at", OffsetDateTime.class).toInstant(),
			resultSet.getObject("updated_at", OffsetDateTime.class).toInstant());
	}
}
