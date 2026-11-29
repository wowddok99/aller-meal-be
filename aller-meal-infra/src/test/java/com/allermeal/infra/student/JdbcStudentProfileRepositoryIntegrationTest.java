package com.allermeal.infra.student;

import static org.junit.jupiter.api.Assertions.*;

import com.allermeal.application.child.ChildAllergenSetupRequiredException;
import com.allermeal.application.student.StudentProfileService;
import com.allermeal.application.student.StudentAllergenService;
import com.allermeal.application.student.StudentNotificationPreferenceService;
import com.allermeal.application.notification.NotificationRequestCreationService;
import com.allermeal.application.notification.NotificationTargetScheduler;
import com.allermeal.application.notification.NotificationTargetReason;
import com.allermeal.application.port.out.command.RegisterSchoolCollectionSubscriptionCommand;
import com.allermeal.application.port.out.command.NotificationTargetCommand;
import com.allermeal.domain.child.ChildProfile;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.child.NotificationPreference;
import com.allermeal.domain.common.EntityTimestamps;
import com.allermeal.domain.notification.NotificationId;
import com.allermeal.domain.notification.NotificationRequest;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.risk.MealRiskLevel;
import com.allermeal.domain.user.UserId;
import com.allermeal.infra.account.JdbcAccountProfileRepository;
import com.allermeal.infra.allergen.JdbcAllergenRepository;
import com.allermeal.infra.child.JdbcChildProfileRepository;
import com.allermeal.infra.child.JdbcChildAllergenRepository;
import com.allermeal.infra.child.JdbcChildNotificationPreferenceRepository;
import com.allermeal.infra.notification.JdbcNotificationRequestRepository;
import com.allermeal.infra.notification.JdbcNotificationTargetRepository;
import com.allermeal.infra.outbox.JdbcOutboxEventRepository;
import com.allermeal.infra.meal.JdbcMealRepository;
import com.allermeal.infra.school.JdbcSchoolCollectionSubscriptionRepository;
import com.allermeal.infra.school.JdbcSchoolRepository;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
final class JdbcStudentProfileRepositoryIntegrationTest {
	private static final Instant NOW = Instant.parse("2026-11-18T00:00:00Z");
	private String container;
	private JdbcTemplate jdbc;
	private DriverManagerDataSource dataSource;
	private UUID owner;
	private UUID oldChild;
	private UUID oldChildWithAllergen;
	private UUID school;

	@BeforeAll
	void migrateExistingDataInOwnedPostgres() throws Exception {
		try {
			container = docker("run", "--rm", "-d", "--label", "allermeal.test=student-profile-v32",
				"-e", "POSTGRES_DB=student_profile_it", "-e", "POSTGRES_USER=student_it",
				"-e", "POSTGRES_PASSWORD=isolated-test-password", "-p", "127.0.0.1::5432", "postgres:17.5-alpine").trim();
			String mapped = docker("port", container, "5432/tcp").trim();
			int port = Integer.parseInt(mapped.substring(mapped.lastIndexOf(':') + 1));
			dataSource = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:" + port + "/student_profile_it",
				"student_it", "isolated-test-password");
			jdbc = new JdbcTemplate(dataSource);
			long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
			while (true) {
				try { jdbc.queryForObject("SELECT 1", Integer.class); break; }
				catch (RuntimeException failure) {
					if (System.nanoTime() >= deadline) throw failure;
					Thread.sleep(100);
				}
			}
			Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").target("31").load().migrate();
			owner = UUID.randomUUID(); oldChild = UUID.randomUUID(); school = UUID.randomUUID();
			jdbc.update("""
				INSERT INTO users (user_id, encrypted_email, email_search_hash, password_hash, role, status,
				 email_verification_status, session_version, usage_type, created_at, updated_at)
				VALUES (?, 'v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==', ?, 'hash', 'MEMBER',
				 'ACTIVE', 'VERIFIED', 0, 'STUDENT', ?, ?)
				""", owner, "a".repeat(64), Timestamp.from(NOW), Timestamp.from(NOW));
			school = insertSchool("OLD");
			jdbc.update("""
				INSERT INTO child_profiles (child_id, user_id, name, grade, class_number, school_id, created_at, updated_at)
				VALUES (?, ?, '기존 자녀', 3, 2, ?, ?, ?)
				""", oldChild, owner, school, Timestamp.from(NOW), Timestamp.from(NOW));
			jdbc.update("""
				INSERT INTO notification_preferences (child_id, email_enabled, notification_time, timezone, created_at, updated_at)
				VALUES (?, TRUE, '08:00', 'Asia/Seoul', ?, ?)
				""", oldChild, Timestamp.from(NOW), Timestamp.from(NOW));
			oldChildWithAllergen = UUID.randomUUID();
			jdbc.update("""
				INSERT INTO child_profiles (child_id, user_id, name, grade, class_number, school_id, created_at, updated_at)
				VALUES (?, ?, '기존 알레르기 자녀', 3, 2, ?, ?, ?)
				""", oldChildWithAllergen, owner, school, Timestamp.from(NOW), Timestamp.from(NOW));
			jdbc.update("INSERT INTO child_profile_allergens (child_id, allergen_code) VALUES (?, 2)", oldChildWithAllergen);
			Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
		} catch (Exception | AssertionError failure) { cleanup(); throw failure; }
	}

	@Test
	void migrationPreservesChildAndConstrainsSelfShapeAndUniqueness() {
		var child = jdbc.queryForMap("SELECT * FROM child_profiles WHERE child_id = ?", oldChild);
		assertEquals("CHILD", child.get("profile_kind"));
		assertEquals("UNSET", child.get("allergen_status"));
		var configured = new JdbcChildAllergenRepository(JdbcClient.create(dataSource))
			.find(new UserId(owner), new ChildProfileId(oldChildWithAllergen)).orElseThrow();
		assertEquals(StudentAllergenStatus.SET, configured.status());
		assertEquals(List.of(2), configured.allergenCodes());
		assertTrue(jdbc.queryForObject("SELECT email_enabled FROM notification_preferences WHERE child_id = ?", Boolean.class, oldChild));
		assertEquals("기존 자녀", child.get("name"));
		assertEquals(3, ((Number) child.get("grade")).intValue());
		assertEquals(2, ((Number) child.get("class_number")).intValue());
		assertEquals("STUDENT", jdbc.queryForObject("SELECT usage_type FROM users WHERE user_id = ?", String.class, owner));
		UUID self = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, school_id, profile_kind, allergen_status, created_at, updated_at)
			VALUES (?, ?, ?, 'SELF', 'UNSET', ?, ?)
			""", self, owner, school, Timestamp.from(NOW), Timestamp.from(NOW));
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, school_id, profile_kind, allergen_status, created_at, updated_at)
			VALUES (?, ?, ?, 'SELF', 'UNSET', ?, ?)
			""", UUID.randomUUID(), owner, school, Timestamp.from(NOW), Timestamp.from(NOW)));
		assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, school_id, profile_kind, created_at, updated_at)
			VALUES (?, ?, ?, 'CHILD', ?, ?)
			""", UUID.randomUUID(), owner, school, Timestamp.from(NOW), Timestamp.from(NOW)));
		var children = new JdbcChildProfileRepository(JdbcClient.create(dataSource));
		assertEquals(2, children.findAllByOwnerId(new UserId(owner)).size());
		assertTrue(children.findByIdAndOwnerId(new ChildProfileId(self), new UserId(owner)).isEmpty());
		assertFalse(children.deleteByIdAndOwnerId(new ChildProfileId(self), new UserId(owner)));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM child_profiles WHERE child_id = ?", Integer.class, self));
	}


	@Test
	void childWithoutSetupKeepsExistingEmailButMustSetCriteriaBeforeEnablingAgain() {
		JdbcClient client = JdbcClient.create(dataSource);
		var allergens = new JdbcChildAllergenRepository(client);
		var notifications = new JdbcChildNotificationPreferenceRepository(client);
		var transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		var ownerId = new UserId(owner);
		var childId = new ChildProfileId(UUID.randomUUID());
		var updatedTime = LocalTime.of(9, 0);
		new JdbcChildProfileRepository(client).save(ChildProfile.create(
			childId, ownerId, "알림 검증 자녀", 1, 1, new SchoolId(school), NOW));
		jdbc.update("""
			INSERT INTO notification_preferences (child_id, email_enabled, notification_time, timezone, created_at, updated_at)
			VALUES (?, TRUE, '08:00', 'Asia/Seoul', ?, ?)
			""", childId.value(), Timestamp.from(NOW), Timestamp.from(NOW));

		assertEquals(StudentAllergenStatus.UNSET, allergens.find(ownerId, childId).orElseThrow().status());
		var enabled = NotificationPreference.create(childId, true, updatedTime, "Asia/Seoul", EntityTimestamps.createdAt(NOW));
		var disabled = NotificationPreference.create(childId, false, updatedTime, "Asia/Seoul", EntityTimestamps.createdAt(NOW));
		assertTrue(transaction.execute(ignored -> notifications.upsert(ownerId, enabled)).orElseThrow().emailEnabled());
		assertFalse(transaction.execute(ignored -> notifications.upsert(ownerId, disabled)).orElseThrow().emailEnabled());
		assertThrows(ChildAllergenSetupRequiredException.class,
			() -> transaction.execute(ignored -> notifications.upsert(ownerId, enabled)));

		transaction.executeWithoutResult(ignored -> assertTrue(allergens.replaceAll(ownerId, childId, List.of())));
		assertEquals(StudentAllergenStatus.NONE, allergens.find(ownerId, childId).orElseThrow().status());
		assertEquals(1, allergens.find(ownerId, childId).orElseThrow().profileVersion());
		assertEquals(3L, jdbc.queryForObject("SELECT context_version FROM child_profiles WHERE child_id = ?", Long.class, childId.value()));
		assertTrue(transaction.execute(ignored -> notifications.upsert(ownerId, enabled)).orElseThrow().emailEnabled());
		transaction.executeWithoutResult(ignored -> assertTrue(allergens.replaceAll(ownerId, childId, List.of(2))));
		var selected = allergens.find(ownerId, childId).orElseThrow();
		assertEquals(StudentAllergenStatus.SET, selected.status());
		assertEquals(2, selected.profileVersion());
		assertEquals(5L, jdbc.queryForObject("SELECT context_version FROM child_profiles WHERE child_id = ?", Long.class, childId.value()));
		assertEquals(List.of(2), selected.allergenCodes());
		assertTrue(new JdbcChildProfileRepository(client).deleteByIdAndOwnerId(childId, ownerId));
	}

	@Test
	void concurrentFirstSchoolSaveCreatesOneSelfAndOneSubscription() throws Exception {
		UUID student = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO users (user_id, encrypted_email, email_search_hash, password_hash, role, status,
				 email_verification_status, session_version, usage_type, created_at, updated_at)
			VALUES (?, 'v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==', ?, 'hash', 'ADMIN',
				 'ACTIVE', 'VERIFIED', 0, 'STUDENT', ?, ?)
			""", student, "b".repeat(64), Timestamp.from(NOW), Timestamp.from(NOW));
		UUID studentSchool = insertSchool("NEW");
		JdbcClient client = JdbcClient.create(dataSource);
		var service = new StudentProfileService(new JdbcAccountProfileRepository(client),
			new JdbcStudentProfileRepository(client), new JdbcSchoolRepository(client),
			new JdbcSchoolCollectionSubscriptionRepository(client),
			new JdbcNotificationRequestRepository(client), Clock.fixed(NOW, ZoneOffset.UTC));
		var transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		var start = new CountDownLatch(1);
		var pool = Executors.newFixedThreadPool(2);
		try {
			var first = pool.submit(() -> { start.await(); return transaction.execute(status ->
				service.saveSchool(new UserId(student), 0, new SchoolId(studentSchool))); });
			var second = pool.submit(() -> { start.await(); return transaction.execute(status ->
				service.saveSchool(new UserId(student), 0, new SchoolId(studentSchool))); });
			start.countDown();
			assertEquals(0L, first.get(10, TimeUnit.SECONDS).version());
			assertEquals(0L, second.get(10, TimeUnit.SECONDS).version());
			assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM child_profiles WHERE user_id = ? AND profile_kind = 'SELF'", Integer.class, student));
			assertEquals(1, jdbc.queryForObject("SELECT registered_child_count FROM school_collection_subscriptions WHERE school_id = ?", Integer.class, studentSchool));
			assertEquals(0, jdbc.queryForObject("SELECT context_version FROM child_profiles WHERE user_id = ? AND profile_kind = 'SELF'", Integer.class, student));
			UUID changedSchool = insertSchool("CHANGED");
			transaction.executeWithoutResult(status -> service.saveSchool(new UserId(student), 0, new SchoolId(changedSchool)));
			assertEquals(1, jdbc.queryForObject("SELECT context_version FROM child_profiles WHERE user_id = ? AND profile_kind = 'SELF'", Integer.class, student));
			assertEquals(0, jdbc.queryForObject("SELECT registered_child_count FROM school_collection_subscriptions WHERE school_id = ?", Integer.class, studentSchool));
			assertEquals(1, jdbc.queryForObject("SELECT registered_child_count FROM school_collection_subscriptions WHERE school_id = ?", Integer.class, changedSchool));
		} finally {
			pool.shutdown();
			assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
		}
	}

	@Test
	void selfAllergenDecisionsPersistWithoutLeakingToChildAndRollbackOnInvalidCode() {
		UUID student = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO users (user_id, encrypted_email, email_search_hash, password_hash, role, status,
				 email_verification_status, session_version, usage_type, created_at, updated_at)
			VALUES (?, 'v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==', ?, 'hash', 'MEMBER',
				 'ACTIVE', 'VERIFIED', 0, 'STUDENT', ?, ?)
			""", student, "c".repeat(64), Timestamp.from(NOW), Timestamp.from(NOW));
		JdbcClient client = JdbcClient.create(dataSource);
		var repository = new JdbcStudentProfileRepository(client);
		var transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		StudentProfile initial = transaction.execute(status -> repository.insert(
			StudentProfile.create(new UserId(student), new SchoolId(school), NOW)));
		assertEquals(StudentAllergenStatus.UNSET, initial.allergenStatus());
		assertNull(initial.allergenUpdatedAt());
		StudentProfile selected = transaction.execute(status -> repository.replaceAllergens(initial,
			StudentAllergenStatus.SET, List.of(2), NOW.plusSeconds(60)));
		assertEquals(StudentAllergenStatus.SET, selected.allergenStatus());
		assertEquals(NOW.plusSeconds(60), selected.allergenUpdatedAt());
		assertEquals(1, selected.contextVersion());
		assertEquals(List.of(2), repository.findAllergenCodes(selected));
		assertEquals(List.of(), new JdbcChildAllergenRepository(client)
			.findAllergenCodes(new UserId(student), new ChildProfileId(initial.id())));
		StudentProfile none = transaction.execute(status -> repository.replaceAllergens(selected,
			StudentAllergenStatus.NONE, List.of(), NOW.plusSeconds(120)));
		assertEquals(List.of(), repository.findAllergenCodes(none));
		assertEquals(2, none.contextVersion());
		assertThrows(DataIntegrityViolationException.class, () -> transaction.execute(status ->
			repository.replaceAllergens(none, StudentAllergenStatus.SET, List.of(999), NOW.plusSeconds(180))));
		StudentProfile afterRollback = repository.findByOwnerId(new UserId(student)).orElseThrow();
		assertEquals(StudentAllergenStatus.NONE, afterRollback.allergenStatus());
		assertEquals(2, afterRollback.contextVersion());
		assertEquals(List.of(), repository.findAllergenCodes(afterRollback));
	}

	@Test
	void studentAndChildNotificationPipelineRejectsUnsetAndStaleContext() {
		UUID student = UUID.randomUUID(), parent = UUID.randomUUID(), child = UUID.randomUUID();
		for (UUID account : List.of(student, parent)) {
			jdbc.update("""
				INSERT INTO users (user_id, encrypted_email, email_search_hash, password_hash, role, status,
				 email_verification_status, session_version, usage_type, created_at, updated_at)
				VALUES (?, 'v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==', ?, 'hash', 'MEMBER',
				 'ACTIVE', 'VERIFIED', 0, ?, ?, ?)
				""", account, UUID.randomUUID().toString().replace("-", "").repeat(2),
				account.equals(student) ? "STUDENT" : "PARENT", Timestamp.from(NOW), Timestamp.from(NOW));
		}
		jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, name, grade, class_number, school_id, created_at, updated_at)
			VALUES (?, ?, '자녀', 3, 1, ?, ?, ?)
			""", child, parent, school, Timestamp.from(NOW), Timestamp.from(NOW));
		JdbcClient client = JdbcClient.create(dataSource);
		var studentRepository = new JdbcStudentProfileRepository(client);
		var preferences = new JdbcChildNotificationPreferenceRepository(client);
		var targets = new JdbcNotificationTargetRepository(client);
		var requests = new JdbcNotificationRequestRepository(client);
		var transaction = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
		var clock = Clock.fixed(NOW, ZoneOffset.UTC);
		StudentProfile self = transaction.execute(status -> studentRepository.insert(
			StudentProfile.create(new UserId(student), new SchoolId(school), NOW)));
		new JdbcSchoolCollectionSubscriptionRepository(client).registerChild(
			new RegisterSchoolCollectionSubscriptionCommand(new SchoolId(school), NOW));
		var selfPreference = NotificationPreference.create(new ChildProfileId(self.id()), true,
			LocalTime.of(8, 30), "Asia/Seoul", EntityTimestamps.createdAt(NOW));
		var childPreference = NotificationPreference.create(new ChildProfileId(child), true,
			LocalTime.of(8, 30), "Asia/Seoul", EntityTimestamps.createdAt(NOW));
		assertTrue(preferences.upsertStudent(new UserId(student), selfPreference).isPresent());
		// 이전 버전에서 켜 둔 자녀 알림은 미설정 상태에서도 저장값을 보존한다.
		jdbc.update("INSERT INTO notification_preferences (child_id, email_enabled, notification_time, timezone, created_at, updated_at) VALUES (?, true, '08:30', 'Asia/Seoul', ?, ?)", child, Timestamp.from(NOW), Timestamp.from(NOW));
		var unsetTargets = new NotificationTargetScheduler(targets, new JdbcChildAllergenRepository(client),
			studentRepository, new JdbcMealRepository(client), clock);
		LocalDate unsetDate = LocalDate.of(2028, 11, 17);
		assertEquals(0, transaction.execute(status -> unsetTargets.generate(unsetDate, LocalTime.of(8, 30),
			LocalTime.of(8, 30))).createdTargetCount());
		assertTrue(preferences.findByChildProfileIdAndOwnerId(new ChildProfileId(child), new UserId(parent)).orElseThrow().emailEnabled());
		transaction.executeWithoutResult(status -> assertTrue(new JdbcChildAllergenRepository(client)
			.replaceAll(new UserId(parent), new ChildProfileId(child), List.of())));
		assertTrue(transaction.execute(status -> preferences.upsert(new UserId(parent), childPreference)).isPresent());
		var scheduler = new NotificationTargetScheduler(targets,
			new JdbcChildAllergenRepository(client), studentRepository,
			new JdbcMealRepository(client), clock);
		LocalDate date = LocalDate.of(2028, 11, 18);
		assertEquals(1, transaction.execute(status -> scheduler.generate(date, LocalTime.of(8, 30),
			LocalTime.of(8, 30))).createdTargetCount());
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notification_targets WHERE child_id = ?", Integer.class, self.id()));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_targets WHERE child_id = ?", Integer.class, child));

		StudentProfile none = transaction.execute(status -> studentRepository.replaceAllergens(self,
			StudentAllergenStatus.NONE, List.of(), NOW.plusSeconds(60)));
		assertEquals(1, transaction.execute(status -> scheduler.generate(date, LocalTime.of(8, 30),
			LocalTime.of(8, 30))).createdTargetCount());
		assertEquals(0, transaction.execute(status -> scheduler.generate(date, LocalTime.of(8, 30),
			LocalTime.of(8, 30))).createdTargetCount());
		assertEquals(none.contextVersion(), jdbc.queryForObject(
			"SELECT context_version FROM notification_targets WHERE child_id = ?", Long.class, self.id()));
		var creator = new NotificationRequestCreationService(requests, new JdbcOutboxEventRepository(jdbc), clock);
		int outboxBefore = jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class);
		assertEquals(2, transaction.execute(status -> creator.createPendingEmailRequests(20)).createdCount());
		assertEquals(0, transaction.execute(status -> creator.createPendingEmailRequests(20)).createdCount());
		assertEquals(outboxBefore + 2, jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND status = 'PENDING'", Integer.class, child));
		UUID childRequestId = jdbc.queryForObject("SELECT notification_id FROM notification_requests WHERE child_id = ?", UUID.class, child);
		NotificationRequest originalChild = requests.findById(new NotificationId(childRequestId)).orElseThrow();
		NotificationRequest correction = NotificationRequest.pending(new NotificationId(UUID.randomUUID()),
			originalChild.notificationTargetId(), new ChildProfileId(child), new UserId(parent), date,
			originalChild.channel(), originalChild.reason(), "e".repeat(64), originalChild.correctionKey(),
			"f".repeat(64), false, null, 3, NOW);
		var correctionSave = transaction.execute(status -> requests.saveCorrectionAware(correction));
		assertTrue(correctionSave.created());
		assertTrue(correctionSave.correction());
		assertEquals(1, correctionSave.canceledSupersededCount());
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND status = 'PENDING'", Integer.class, child));

		var service = new StudentProfileService(new JdbcAccountProfileRepository(client), studentRepository,
			new JdbcSchoolRepository(client), new JdbcSchoolCollectionSubscriptionRepository(client), requests, clock);
		UUID changedSchool = insertSchool("PIPELINE_CHANGED");
		transaction.executeWithoutResult(status -> service.saveSchool(new UserId(student), 0, new SchoolId(changedSchool)));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND status = 'CANCELED'", Integer.class, self.id()));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND status = 'PENDING'", Integer.class, child));
		assertTrue(requests.findPendingTargets(20).stream().noneMatch(target -> target.childProfileId().value().equals(self.id())));
		assertEquals(0, transaction.execute(status -> creator.createPendingEmailRequests(20)).createdCount());
		assertEquals(outboxBefore + 2, jdbc.queryForObject("SELECT count(*) FROM outbox_events", Integer.class));
		assertTrue(preferences.upsert(new UserId(parent), NotificationPreference.create(new ChildProfileId(child),
			false, LocalTime.of(8, 30), "Asia/Seoul", EntityTimestamps.createdAt(NOW))).isPresent());

		LocalDate secondDate = date.plusDays(1);
		assertEquals(1, transaction.execute(status -> scheduler.generate(secondDate, LocalTime.of(8, 30),
			LocalTime.of(8, 30))).createdTargetCount());
		assertEquals(1, transaction.execute(status -> creator.createPendingEmailRequests(20)).createdCount());
		var preferenceService = new StudentNotificationPreferenceService(service, preferences, requests, clock);
		transaction.executeWithoutResult(status -> preferenceService.update(new UserId(student), 0,
			false, LocalTime.of(8, 30), "Asia/Seoul"));
		assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND status = 'CANCELED'", Integer.class, self.id()));
		transaction.executeWithoutResult(status -> preferenceService.update(new UserId(student), 0,
			true, LocalTime.of(8, 30), "Asia/Seoul"));
		LocalDate thirdDate = date.plusDays(2);
		assertEquals(1, transaction.execute(status -> scheduler.generate(thirdDate, LocalTime.of(8, 30),
			LocalTime.of(8, 30))).createdTargetCount());
		assertEquals(1, transaction.execute(status -> creator.createPendingEmailRequests(20)).createdCount());
		var allergenService = new StudentAllergenService(service, studentRepository,
			new JdbcAllergenRepository(client), requests, clock);
		transaction.executeWithoutResult(status -> allergenService.replace(new UserId(student), 0,
			StudentAllergenStatus.SET, List.of(2)));
		assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND status = 'CANCELED'", Integer.class, self.id()));
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND status = 'PENDING'", Integer.class, child));
		StudentProfile beforeRace = studentRepository.findByOwnerId(new UserId(student)).orElseThrow();
		var staleCommand = new NotificationTargetCommand(UUID.randomUUID(), new ChildProfileId(self.id()),
			new UserId(student), new SchoolId(changedSchool), date.plusDays(4), LocalTime.of(8, 30),
			"Asia/Seoul", NotificationTargetReason.RISK_PENDING, MealRiskLevel.PENDING, null, 0,
			NOW, true, beforeRace.contextVersion());
		var pool = Executors.newSingleThreadExecutor();
		try {
			var delayedSave = transaction.execute(status -> {
				jdbc.queryForObject("SELECT user_id FROM users WHERE user_id = ? FOR UPDATE", UUID.class, student);
				var pending = pool.submit(() -> transaction.execute(inner -> targets.saveAll(List.of(staleCommand)).createdCount()));
				try { Thread.sleep(100); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException(interrupted); }
				assertFalse(pending.isDone());
				allergenService.replace(new UserId(student), 0, StudentAllergenStatus.NONE, List.of());
				return pending;
			});
			assertEquals(0, delayedSave.get(10, TimeUnit.SECONDS));
			assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notification_targets WHERE notification_target_id = ?", Integer.class,
				staleCommand.notificationTargetId()));
		} catch (Exception failure) {
			throw new IllegalStateException(failure);
		} finally {
			pool.shutdown();
		}

		LocalDate rescheduledDate = date.plusDays(6);
		assertEquals(1, transaction.execute(status -> scheduler.generate(rescheduledDate, LocalTime.of(8, 30), LocalTime.of(8, 30))).createdTargetCount());
		assertEquals(1, transaction.execute(status -> creator.createPendingEmailRequests(20)).createdCount());
		transaction.executeWithoutResult(status -> preferenceService.update(new UserId(student), 0, true, LocalTime.of(9, 0), "Asia/Seoul"));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'CANCELED'", Integer.class, self.id(), rescheduledDate));
		assertEquals(1, transaction.execute(status -> scheduler.generate(rescheduledDate, LocalTime.of(9, 0), LocalTime.of(9, 0))).createdTargetCount());
		assertEquals(1, transaction.execute(status -> creator.createPendingEmailRequests(20)).createdCount());
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'PENDING'", Integer.class, self.id(), rescheduledDate));
		assertEquals(0, transaction.execute(status -> scheduler.generate(rescheduledDate, LocalTime.of(9, 0), LocalTime.of(9, 0))).createdTargetCount());
		jdbc.update("""
			UPDATE notification_requests SET status = 'SENT', attempt_count = 1, sent_at = ?, next_attempt_at = NULL
			WHERE child_id = ? AND notification_date = ? AND status = 'PENDING'
			""", Timestamp.from(NOW), self.id(), rescheduledDate);
		transaction.executeWithoutResult(status -> preferenceService.update(new UserId(student), 0, true, LocalTime.of(10, 0), "Asia/Seoul"));
		assertEquals(0, transaction.execute(status -> scheduler.generate(rescheduledDate, LocalTime.of(10, 0), LocalTime.of(10, 0))).createdTargetCount());

		LocalDate nextDate = rescheduledDate.plusDays(1);
		jdbc.update("""
			UPDATE notification_preferences SET notification_time = '09:00',
			    updated_at = (CAST(? AS date) + TIME '09:05') AT TIME ZONE 'Asia/Seoul'
			WHERE child_id = ?
			""", nextDate, self.id());
		assertEquals(0, transaction.execute(status -> scheduler.generate(nextDate, LocalTime.of(9, 0), LocalTime.of(9, 5))).createdTargetCount());
		jdbc.update("""
			UPDATE notification_preferences SET updated_at = (CAST(? AS date) + TIME '08:55') AT TIME ZONE 'Asia/Seoul'
			WHERE child_id = ?
			""", nextDate, self.id());
		assertEquals(1, transaction.execute(status -> scheduler.generate(nextDate, LocalTime.of(9, 0), LocalTime.of(9, 5))).createdTargetCount());

		LocalDate childDate = rescheduledDate.plusDays(2);
		transaction.executeWithoutResult(status -> preferences.upsert(new UserId(parent), childPreference));
		assertEquals(1, transaction.execute(status -> scheduler.generate(childDate, LocalTime.of(8, 30), LocalTime.of(8, 30))).createdTargetCount());
		transaction.execute(status -> creator.createPendingEmailRequests(20));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'PENDING'", Integer.class, child, childDate));
		transaction.executeWithoutResult(status -> new JdbcChildAllergenRepository(client).replaceAll(new UserId(parent), new ChildProfileId(child), List.of(2)));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'CANCELED'", Integer.class, child, childDate));
		assertEquals(1, transaction.execute(status -> scheduler.generate(childDate, LocalTime.of(8, 30), LocalTime.of(8, 30))).createdTargetCount());
		transaction.execute(status -> creator.createPendingEmailRequests(20));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'PENDING'", Integer.class, child, childDate));
		var childRepository = new JdbcChildProfileRepository(client);
		var childProfile = childRepository.findByIdAndOwnerId(new ChildProfileId(child), new UserId(parent)).orElseThrow();
		transaction.executeWithoutResult(status -> childRepository.save(childProfile.update(childProfile.name(), childProfile.grade(), childProfile.classNumber(), new SchoolId(changedSchool), NOW)));
		assertEquals(2, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'CANCELED'", Integer.class, child, childDate));
		assertEquals(1, transaction.execute(status -> scheduler.generate(childDate, LocalTime.of(8, 30), LocalTime.of(8, 30))).createdTargetCount());
		transaction.execute(status -> creator.createPendingEmailRequests(20));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'PENDING'", Integer.class, child, childDate));

		LocalDate targetOnlyDate = childDate.plusDays(1);
		assertEquals(1, transaction.execute(status -> scheduler.generate(targetOnlyDate, LocalTime.of(8, 30), LocalTime.of(8, 30))).createdTargetCount());
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ?", Integer.class, child, targetOnlyDate));
		transaction.executeWithoutResult(status -> new JdbcChildAllergenRepository(client).replaceAll(new UserId(parent), new ChildProfileId(child), List.of()));
		assertEquals(1, transaction.execute(status -> scheduler.generate(targetOnlyDate, LocalTime.of(8, 45), LocalTime.of(8, 50))).createdTargetCount());
		transaction.execute(status -> creator.createPendingEmailRequests(20));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM notification_requests WHERE child_id = ? AND notification_date = ? AND status = 'PENDING'", Integer.class, child, targetOnlyDate));
	}

	@Test
	void selfNotificationPreferenceAndHistoryStaySeparateFromChild() {
		UUID student = UUID.randomUUID();
		UUID child = UUID.randomUUID();
		UUID self = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO users (user_id, encrypted_email, email_search_hash, password_hash, role, status,
			 email_verification_status, session_version, usage_type, created_at, updated_at)
			VALUES (?, 'v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==', ?, 'hash', 'MEMBER',
			 'ACTIVE', 'VERIFIED', 0, 'STUDENT', ?, ?)
			""", student, "d".repeat(64), Timestamp.from(NOW), Timestamp.from(NOW));
		jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, name, grade, class_number, school_id, created_at, updated_at)
			VALUES (?, ?, '실제 자녀', 4, 1, ?, ?, ?)
			""", child, student, school, Timestamp.from(NOW), Timestamp.from(NOW));
		jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, school_id, profile_kind, allergen_status, created_at, updated_at)
			VALUES (?, ?, ?, 'SELF', 'UNSET', ?, ?)
			""", self, student, school, Timestamp.from(NOW), Timestamp.from(NOW));
		var preferences = new JdbcChildNotificationPreferenceRepository(JdbcClient.create(dataSource));
		var selfPreference = NotificationPreference.create(new ChildProfileId(self), true, LocalTime.of(8, 30),
			"Asia/Seoul", EntityTimestamps.createdAt(NOW));
		assertTrue(preferences.upsertStudent(new UserId(student), selfPreference).isPresent());
		assertTrue(preferences.findByChildProfileIdAndOwnerId(new ChildProfileId(self), new UserId(student)).isEmpty());
		assertTrue(preferences.upsert(new UserId(student), selfPreference).isEmpty());
		assertTrue(preferences.findByStudentProfileIdAndOwnerId(new ChildProfileId(self), new UserId(student)).isPresent());
		var childPreference = NotificationPreference.create(new ChildProfileId(child), false, LocalTime.of(9, 0),
			"Asia/Seoul", EntityTimestamps.createdAt(NOW));
		assertTrue(preferences.upsert(new UserId(student), childPreference).isPresent());
		assertTrue(preferences.findByStudentProfileIdAndOwnerId(new ChildProfileId(child), new UserId(student)).isEmpty());

		UUID selfFirst = insertNotification(student, self, LocalDate.of(2026, 11, 18), "e", "f", "a");
		UUID selfSecond = insertNotification(student, self, LocalDate.of(2026, 11, 19), "b", "c", "d");
		UUID childRequest = insertNotification(student, child, LocalDate.of(2026, 11, 18), "1", "2", "3");
		var requests = new JdbcNotificationRequestRepository(JdbcClient.create(dataSource));
		var firstPage = requests.findHistoryByStudent(new UserId(student), new ChildProfileId(self), 1, 1);
		assertEquals(2, firstPage.totalCount());
		assertEquals(selfSecond, firstPage.notifications().getFirst().notificationId().value());
		var secondPage = requests.findHistoryByStudent(new UserId(student), new ChildProfileId(self), 2, 1);
		assertEquals(selfFirst, secondPage.notifications().getFirst().notificationId().value());
		var childHistory = requests.findHistoryByChild(new UserId(student), new ChildProfileId(child), 1, 20);
		assertEquals(1, childHistory.totalCount());
		assertEquals(childRequest, childHistory.notifications().getFirst().notificationId().value());
		assertEquals(0, requests.findHistoryByStudent(new UserId(student), new ChildProfileId(child), 1, 20).totalCount());
		assertEquals(0, requests.findHistoryByChild(new UserId(student), new ChildProfileId(self), 1, 20).totalCount());
		assertEquals(0, requests.findHistoryByStudent(new UserId(UUID.randomUUID()), new ChildProfileId(self), 1, 20).totalCount());
	}

	private UUID insertNotification(UUID userId, UUID profileId, LocalDate date,
		String dedup, String correction, String content) {
		UUID targetId = UUID.randomUUID();
		UUID requestId = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO notification_targets (notification_target_id, child_id, user_id, school_id,
			 notification_date, notification_time, timezone, reason, meal_count, created_at, updated_at)
			VALUES (?, ?, ?, ?, ?, '08:30:00', 'Asia/Seoul', 'NO_MEAL', 0, ?, ?)
			""", targetId, profileId, userId, school, date, Timestamp.from(NOW), Timestamp.from(NOW));
		jdbc.update("""
			INSERT INTO notification_requests (notification_id, notification_target_id, child_id, user_id,
			 notification_date, channel, reason, dedup_key, correction_key, content_version,
			 is_correction, status, attempt_count, max_attempts, next_attempt_at, created_at, updated_at)
			VALUES (?, ?, ?, ?, ?, 'EMAIL', 'NO_MEAL', ?, ?, ?,
			 false, 'PENDING', 0, 3, ?, ?, ?)
		""", requestId, targetId, profileId, userId, date,
			dedup.repeat(32) + UUID.randomUUID().toString().replace("-", ""),
			correction.repeat(32) + UUID.randomUUID().toString().replace("-", ""),
			content.repeat(64), Timestamp.from(NOW), Timestamp.from(NOW), Timestamp.from(NOW));
		return requestId;
	}

	private UUID insertSchool(String code) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO schools (school_id, neis_school_code, education_office_code, name, address, region, created_at, updated_at)
			VALUES (?, ?, 'TEST', '테스트 학교', '주소', '서울', ?, ?)
			""", id, code, Timestamp.from(NOW), Timestamp.from(NOW));
		return id;
	}

	@AfterAll
	void cleanup() throws Exception {
		if (container == null) return;
		String owned = container; container = null;
		assertEquals("student-profile-v32", docker("inspect", "-f", "{{index .Config.Labels \"allermeal.test\"}}", owned).trim());
		docker("stop", owned);
	}

	private String docker(String... arguments) throws Exception {
		var command = new ArrayList<String>(); command.add("docker"); command.addAll(List.of(arguments));
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		if (!process.waitFor(60, TimeUnit.SECONDS)) { process.destroyForcibly(); throw new IllegalStateException("Docker 명령 시간 초과"); }
		String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		if (process.exitValue() != 0) throw new IllegalStateException("격리 DB 명령 실패: " + output);
		return output;
	}
}
