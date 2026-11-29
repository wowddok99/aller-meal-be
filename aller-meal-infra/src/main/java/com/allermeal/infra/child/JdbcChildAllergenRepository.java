package com.allermeal.infra.child;

import com.allermeal.application.port.out.ChildAllergenRepository;
import com.allermeal.application.port.out.result.ChildAllergenSetupResult;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.user.UserId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcChildAllergenRepository implements ChildAllergenRepository {

	private final JdbcClient jdbcClient;

	public JdbcChildAllergenRepository(JdbcClient jdbcClient) {
		this.jdbcClient = jdbcClient;
	}

	@Override
	@Transactional
	public boolean replaceAll(UserId ownerId, ChildProfileId childProfileId, List<Integer> allergenCodes) {
		StudentAllergenStatus status = allergenCodes.isEmpty() ? StudentAllergenStatus.NONE : StudentAllergenStatus.SET;
		int updated = jdbcClient.sql("""
			UPDATE child_profiles
			SET allergen_status = :status, version = version + 1, context_version = context_version + 1
			WHERE child_id = :childId AND user_id = :userId AND profile_kind = 'CHILD'
			""").param("status", status.name()).param("childId", childProfileId.value()).param("userId", ownerId.value()).update();
		if (updated == 0) {
			return false;
		}
		jdbcClient.sql("""
			UPDATE notification_requests
			SET status = 'CANCELED', next_attempt_at = NULL, sent_at = NULL,
			    failure_code = 'STUDENT_CONTEXT_CHANGED', failure_message = NULL,
			    updated_at = GREATEST(updated_at, CURRENT_TIMESTAMP)
			WHERE child_id = :childId AND user_id = :userId AND status IN ('PENDING', 'RETRY_PENDING')
			""").param("childId", childProfileId.value()).param("userId", ownerId.value()).update();
		jdbcClient.sql("DELETE FROM child_profile_allergens WHERE child_id = :childId")
			.param("childId", childProfileId.value()).update();
		for (Integer allergenCode : allergenCodes) {
			jdbcClient.sql("""
				INSERT INTO child_profile_allergens (child_id, allergen_code)
				VALUES (:childId, :allergenCode)
				""").param("childId", childProfileId.value()).param("allergenCode", allergenCode).update();
		}
		return true;
	}

	@Override
	public Optional<ChildAllergenSetupResult> find(UserId ownerId, ChildProfileId childProfileId) {
		return jdbcClient.sql("""
			SELECT cp.allergen_status, cp.version, cpa.allergen_code
			FROM child_profiles cp
			LEFT JOIN child_profile_allergens cpa ON cpa.child_id = cp.child_id
			WHERE cp.child_id = :childId AND cp.user_id = :userId AND cp.profile_kind = 'CHILD'
			ORDER BY cpa.allergen_code
			""").param("childId", childProfileId.value()).param("userId", ownerId.value()).query(rows -> {
				if (!rows.next()) {
					return Optional.empty();
				}
				StudentAllergenStatus status = StudentAllergenStatus.valueOf(rows.getString("allergen_status"));
				long version = rows.getLong("version");
				List<Integer> codes = new ArrayList<>();
				do {
					Integer code = rows.getObject("allergen_code", Integer.class);
					if (code != null) codes.add(code);
				} while (rows.next());
				return Optional.of(new ChildAllergenSetupResult(status, codes, version));
			});
	}

	@Override
	public List<Integer> findAllergenCodes(UserId ownerId, ChildProfileId childProfileId) {
		return find(ownerId, childProfileId).map(ChildAllergenSetupResult::allergenCodes).orElseGet(List::of);
	}
}
