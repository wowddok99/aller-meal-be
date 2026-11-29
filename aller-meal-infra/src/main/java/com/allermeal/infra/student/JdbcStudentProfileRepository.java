package com.allermeal.infra.student;

import com.allermeal.application.port.out.StudentProfileRepository;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.UserId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcStudentProfileRepository implements StudentProfileRepository {
	private static final String SELECT = """
		SELECT child_id, user_id, school_id, allergen_status, version, context_version, allergen_updated_at, created_at, updated_at
		FROM child_profiles WHERE user_id = :userId AND profile_kind = 'SELF'
		""";
	private final JdbcClient jdbc;

	public JdbcStudentProfileRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

	@Override
	public Optional<StudentProfile> findByOwnerId(UserId ownerId) {
		return jdbc.sql(SELECT).param("userId", ownerId.value()).query(this::map).optional();
	}

	@Override
	public Optional<StudentProfile> findByOwnerIdForUpdate(UserId ownerId) {
		return jdbc.sql(SELECT + " FOR UPDATE").param("userId", ownerId.value()).query(this::map).optional();
	}

	@Override
	public StudentProfile insert(StudentProfile profile) {
		return jdbc.sql("""
			INSERT INTO child_profiles (child_id, user_id, school_id, profile_kind, allergen_status,
			    context_version, created_at, updated_at)
			VALUES (:id, :userId, :schoolId, 'SELF', 'UNSET', 0, :createdAt, :updatedAt)
			RETURNING child_id, user_id, school_id, allergen_status, version, context_version, allergen_updated_at, created_at, updated_at
			""")
			.param("id", profile.id()).param("userId", profile.ownerId().value())
			.param("schoolId", profile.schoolId().value()).param("createdAt", Timestamp.from(profile.createdAt()))
			.param("updatedAt", Timestamp.from(profile.updatedAt())).query(this::map).single();
	}

	@Override
	public StudentProfile replaceSchool(StudentProfile profile, SchoolId schoolId, Instant changedAt) {
		return jdbc.sql("""
			UPDATE child_profiles
			SET school_id = :schoolId, updated_at = :updatedAt,
			    version = version + 1, context_version = context_version + 1
			WHERE child_id = :id AND user_id = :userId AND profile_kind = 'SELF' AND version = :version
			RETURNING child_id, user_id, school_id, allergen_status, version, context_version, allergen_updated_at, created_at, updated_at
			""")
			.param("id", profile.id()).param("userId", profile.ownerId().value())
			.param("schoolId", schoolId.value()).param("updatedAt", Timestamp.from(changedAt))
			.param("version", profile.version()).query(this::map).single();
	}

	@Override
	public List<Integer> findAllergenCodes(StudentProfile profile) {
		return jdbc.sql("""
			SELECT allergen.allergen_code
			FROM child_profile_allergens allergen
			JOIN child_profiles student ON student.child_id = allergen.child_id
			WHERE student.child_id = :id AND student.user_id = :userId AND student.profile_kind = 'SELF'
			ORDER BY allergen.allergen_code
			""")
			.param("id", profile.id()).param("userId", profile.ownerId().value())
			.query(Integer.class).list();
	}

	@Override
	public StudentProfile replaceAllergens(StudentProfile profile, StudentAllergenStatus status,
		List<Integer> codes, Instant changedAt) {
		StudentProfile updated = jdbc.sql("""
			UPDATE child_profiles
			SET allergen_status = :status, allergen_updated_at = :updatedAt, updated_at = :updatedAt,
			    version = version + 1, context_version = context_version + 1
			WHERE child_id = :id AND user_id = :userId AND profile_kind = 'SELF' AND version = :version
			RETURNING child_id, user_id, school_id, allergen_status, version, context_version, allergen_updated_at, created_at, updated_at
			""")
			.param("status", status.name()).param("updatedAt", Timestamp.from(changedAt))
			.param("id", profile.id()).param("userId", profile.ownerId().value())
			.param("version", profile.version()).query(this::map).single();
		jdbc.sql("DELETE FROM child_profile_allergens WHERE child_id = :id")
			.param("id", profile.id()).update();
		for (Integer code : codes) {
			jdbc.sql("INSERT INTO child_profile_allergens(child_id, allergen_code) VALUES (:id, :code)")
				.param("id", profile.id()).param("code", code).update();
		}
		return updated;
	}

	private StudentProfile map(ResultSet row, int ignored) throws SQLException {
		return new StudentProfile(row.getObject("child_id", UUID.class),
			new UserId(row.getObject("user_id", UUID.class)), new SchoolId(row.getObject("school_id", UUID.class)),
			StudentAllergenStatus.valueOf(row.getString("allergen_status")), row.getLong("version"),
			row.getLong("context_version"), row.getTimestamp("allergen_updated_at") == null ? null
				: row.getTimestamp("allergen_updated_at").toInstant(), row.getTimestamp("created_at").toInstant(),
			row.getTimestamp("updated_at").toInstant());
	}
}
