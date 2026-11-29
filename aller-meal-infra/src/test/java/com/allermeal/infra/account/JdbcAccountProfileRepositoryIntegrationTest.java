package com.allermeal.infra.account;

import static org.junit.jupiter.api.Assertions.*;

import com.allermeal.application.account.AccountProfileService;
import com.allermeal.application.port.out.AccountProfileRepository;
import com.allermeal.domain.user.UserId;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
final class JdbcAccountProfileRepositoryIntegrationTest {
	private static final Instant NOW = Instant.parse("2026-11-01T00:00:00Z");
	private static final String CIPHER = "v1:test:AAAAAAAAAAAAAAAA:AAAAAAAAAAAAAAAAAAAAAA==";
	private String containerId;
	private AnnotationConfigApplicationContext context;
	private JdbcTemplate jdbc;
	private AccountProfileService service;
	private final AtomicBoolean failDecrypt = new AtomicBoolean();

	@BeforeAll void startIsolatedPostgres() throws Exception {
		try {
			containerId = docker("run", "--rm", "-d", "--label", "allermeal.test=student-profile-edit",
				"-e", "POSTGRES_DB=student_profile_edit_it", "-e", "POSTGRES_USER=profile_edit_it",
				"-e", "POSTGRES_PASSWORD=isolated-test-password", "-p", "127.0.0.1::5432", "postgres:17.5-alpine").trim();
			String mapped = docker("port", containerId, "5432/tcp").trim();
			int port = Integer.parseInt(mapped.substring(mapped.lastIndexOf(':') + 1));
			DataSource dataSource = new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:" + port + "/student_profile_edit_it",
				"profile_edit_it", "isolated-test-password");
			jdbc = new JdbcTemplate(dataSource);
			awaitPostgres();
			Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load().migrate();
			context = new AnnotationConfigApplicationContext();
			context.register(TransactionConfiguration.class);
			context.registerBean(DataSource.class, () -> dataSource);
			context.registerBean(DataSourceTransactionManager.class, () -> new DataSourceTransactionManager(dataSource));
			context.registerBean(AccountProfileRepository.class, () -> new JdbcAccountProfileRepository(JdbcClient.create(dataSource)));
			context.registerBean(AccountProfileService.class, () -> new AccountProfileService(context.getBean(AccountProfileRepository.class),
				cipher -> { if (failDecrypt.get()) throw new IllegalStateException("이메일 복호화에 실패했습니다."); return "owner@example.test"; },
				Clock.fixed(NOW, ZoneOffset.UTC)));
			context.refresh();
			service = context.getBean(AccountProfileService.class);
			assertTrue(AopUtils.isAopProxy(service), "실제 @Transactional 프록시가 필요합니다.");
		} catch (Exception | AssertionError failure) {
			cleanup();
			throw failure;
		}
	}

	@BeforeEach void resetOnlyIsolatedFixtures() {
		failDecrypt.set(false);
		jdbc.execute("TRUNCATE users, schools CASCADE");
	}

	@Test void updatesOnlyOwnerDisplayNameAndPreservesRelatedData() {
		UUID owner = account("STUDENT");
		UUID other = account("PARENT");
		UUID school = UUID.randomUUID();
		UUID self = UUID.randomUUID();
		UUID child = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO schools (school_id, neis_school_code, education_office_code, name, address, region, created_at, updated_at)
			VALUES (?, 'EDIT', 'EDIT', '테스트 학교', '테스트 주소', '테스트 지역', ?, ?)
			""", school, timestamp(NOW), timestamp(NOW));
		jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, school_id, profile_kind, allergen_status, created_at, updated_at)
			VALUES (?, ?, ?, 'SELF', 'SET', ?, ?)
			""", self, owner, school, timestamp(NOW), timestamp(NOW));
		jdbc.update("""
			INSERT INTO child_profiles (child_id, user_id, name, grade, class_number, school_id, created_at, updated_at)
			VALUES (?, ?, '테스트 자녀', 3, 2, ?, ?, ?)
			""", child, owner, school, timestamp(NOW), timestamp(NOW));
		jdbc.update("INSERT INTO child_profile_allergens (child_id, allergen_code) VALUES (?, 1)", self);
		jdbc.update("""
			INSERT INTO notification_preferences (child_id, email_enabled, notification_time, timezone, created_at, updated_at)
			VALUES (?, true, '07:00', 'Asia/Seoul', ?, ?)
			""", self, timestamp(NOW), timestamp(NOW));
		Map<String, Object> accountBefore = jdbc.queryForMap("SELECT * FROM users WHERE user_id = ?", owner);
		Map<String, Object> otherBefore = jdbc.queryForMap("SELECT * FROM users WHERE user_id = ?", other);
		List<Map<String, Object>> profilesBefore = jdbc.queryForList("SELECT * FROM child_profiles WHERE user_id = ? ORDER BY child_id", owner);
		List<Map<String, Object>> allergensBefore = jdbc.queryForList("SELECT * FROM child_profile_allergens WHERE child_id = ?", self);
		List<Map<String, Object>> preferencesBefore = jdbc.queryForList("SELECT * FROM notification_preferences WHERE child_id = ?", self);

		var result = service.updateDisplayName(new UserId(owner), 0, " \uFEFF새 이름 ");
		assertEquals("새 이름", result.displayName());
		assertEquals("owner@example.test", result.email());
		assertEquals("STUDENT", result.usageType());
		Map<String, Object> accountAfter = jdbc.queryForMap("SELECT * FROM users WHERE user_id = ?", owner);
		assertEquals("표시 이름", accountBefore.remove("display_name"));
		assertEquals("새 이름", accountAfter.remove("display_name"));
		assertEquals(accountBefore, accountAfter);
		assertEquals(otherBefore, jdbc.queryForMap("SELECT * FROM users WHERE user_id = ?", other));
		assertEquals(profilesBefore, jdbc.queryForList("SELECT * FROM child_profiles WHERE user_id = ? ORDER BY child_id", owner));
		assertEquals(allergensBefore, jdbc.queryForList("SELECT * FROM child_profile_allergens WHERE child_id = ?", self));
		assertEquals(preferencesBefore, jdbc.queryForList("SELECT * FROM notification_preferences WHERE child_id = ?", self));
	}

	@Test void failedResponseDecryptionLeavesNameUnchangedAndNullCanClearIt() {
		UUID owner = account("STUDENT");
		failDecrypt.set(true);
		assertThrows(IllegalStateException.class, () -> service.updateDisplayName(new UserId(owner), 0, "새 이름"));
		assertEquals("표시 이름", jdbc.queryForObject("SELECT display_name FROM users WHERE user_id = ?", String.class, owner));
		failDecrypt.set(false);
		assertNull(service.updateDisplayName(new UserId(owner), 0, null).displayName());
		assertNull(jdbc.queryForObject("SELECT display_name FROM users WHERE user_id = ?", String.class, owner));
	}

	private UUID account(String usageType) {
		UUID id = UUID.randomUUID();
		jdbc.update("""
			INSERT INTO users (user_id, encrypted_email, email_search_hash, password_hash, role, status,
			 email_verification_status, created_at, updated_at, display_name, usage_type)
			VALUES (?, ?, ?, 'password-hash', 'MEMBER', 'ACTIVE', 'VERIFIED', ?, ?, '표시 이름', ?)
			""", id, CIPHER, UUID.randomUUID().toString().replace("-", "").repeat(2),
			timestamp(NOW), timestamp(NOW), usageType);
		return id;
	}

	private Timestamp timestamp(Instant instant) { return Timestamp.from(instant); }

	private void awaitPostgres() throws InterruptedException {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		RuntimeException lastFailure = null;
		while (System.nanoTime() < deadline) {
			try { if (Integer.valueOf(1).equals(jdbc.queryForObject("SELECT 1", Integer.class))) return; }
			catch (RuntimeException failure) { lastFailure = failure; }
			Thread.sleep(100);
		}
		throw new IllegalStateException("격리 PostgreSQL이 제한 시간 안에 준비되지 않았습니다.", lastFailure);
	}

	@AfterAll void cleanup() throws Exception {
		if (context != null) { context.close(); context = null; }
		if (containerId != null) {
			String ownedId = containerId;
			containerId = null;
			docker("stop", ownedId);
		}
	}

	private String docker(String... arguments) throws Exception {
		var command = new ArrayList<String>();
		command.add("docker");
		command.addAll(List.of(arguments));
		Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
		if (!process.waitFor(60, TimeUnit.SECONDS)) {
			process.destroyForcibly();
			throw new IllegalStateException("Docker 명령이 시간 초과되었습니다.");
		}
		String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		if (process.exitValue() != 0) throw new IllegalStateException("격리 PostgreSQL Docker 명령에 실패했습니다: " + output);
		return output;
	}

	@Configuration(proxyBeanMethods = false)
	@EnableTransactionManagement
	private static class TransactionConfiguration { }
}
