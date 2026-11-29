package com.allermeal.application.student;

import com.allermeal.application.port.out.AllergenRepository;
import com.allermeal.application.port.out.StudentProfileRepository;
import com.allermeal.application.port.out.NotificationRequestRepository;
import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.student.StudentAllergenStatus;
import com.allermeal.domain.student.StudentProfile;
import com.allermeal.domain.user.UserId;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.transaction.annotation.Transactional;

public class StudentAllergenService {
	private final StudentProfileService studentProfiles;
	private final StudentProfileRepository repository;
	private final AllergenRepository allergens;
	private final NotificationRequestRepository notifications;
	private final Clock clock;

	public StudentAllergenService(StudentProfileService studentProfiles, StudentProfileRepository repository,
		AllergenRepository allergens, NotificationRequestRepository notifications, Clock clock) {
		this.studentProfiles = studentProfiles;
		this.repository = repository;
		this.allergens = allergens;
		this.notifications = notifications;
		this.clock = clock;
	}

	public StudentAllergenResult find(UserId ownerId, long sessionVersion) {
		StudentAllergenSnapshot snapshot = studentProfiles.findAllergenSnapshot(ownerId, sessionVersion);
		return result(snapshot.profile(), snapshot.codes());
	}

	@Transactional
	public StudentAllergenResult replace(UserId ownerId, long sessionVersion,
		StudentAllergenStatus status, List<Integer> codes) {
		List<Integer> normalized = normalize(status, codes);
		StudentProfile profile = studentProfiles.lockSaved(ownerId, sessionVersion);
		List<Integer> current = repository.findAllergenCodes(profile);
		if (profile.allergenStatus() == status && current.equals(normalized)) return result(profile, current);
		StudentProfile updated = repository.replaceAllergens(profile, status, normalized, clock.instant());
		notifications.cancelPendingForStudentProfile(ownerId, new ChildProfileId(profile.id()), clock.instant());
		return result(updated, normalized);
	}

	private List<Integer> normalize(StudentAllergenStatus status, List<Integer> codes) {
		if (status == null || codes == null || codes.stream().anyMatch(code -> code == null || code <= 0))
			throw new InvalidStudentAllergenRequestException();
		if (new HashSet<>(codes).size() != codes.size()) throw new InvalidStudentAllergenRequestException();
		if ((status == StudentAllergenStatus.SET) != !codes.isEmpty()) throw new InvalidStudentAllergenRequestException();
		Set<Integer> valid = allergens.findAll().stream().map(allergen -> allergen.code()).collect(java.util.stream.Collectors.toSet());
		if (!valid.containsAll(codes)) throw new InvalidStudentAllergenRequestException();
		return List.copyOf(new TreeSet<>(codes));
	}

	private StudentAllergenResult result(StudentProfile profile, List<Integer> codes) {
		return new StudentAllergenResult(profile.allergenStatus(), codes, profile.allergenUpdatedAt());
	}
}
