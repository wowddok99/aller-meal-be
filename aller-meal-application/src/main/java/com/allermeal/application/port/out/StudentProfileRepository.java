package com.allermeal.application.port.out;

import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.UserId;
import java.time.Instant;
import java.util.Optional;
import java.util.List;
import com.allermeal.domain.student.StudentAllergenStatus;

public interface StudentProfileRepository {
	Optional<StudentProfile> findByOwnerId(UserId ownerId);
	Optional<StudentProfile> findByOwnerIdForUpdate(UserId ownerId);
	StudentProfile insert(StudentProfile profile);
	StudentProfile replaceSchool(StudentProfile profile, SchoolId schoolId, Instant changedAt);
	List<Integer> findAllergenCodes(StudentProfile profile);
	StudentProfile replaceAllergens(StudentProfile profile, StudentAllergenStatus status, List<Integer> codes, Instant changedAt);
}
