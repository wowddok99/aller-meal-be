package com.allermeal.api.account;

import com.allermeal.api.account.request.StudentSchoolUpdateRequest;
import com.allermeal.api.account.response.StudentProfileResponse;
import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.application.student.InvalidStudentProfileRequestException;
import com.allermeal.application.student.StudentProfileService;
import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.user.User;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/account/student-profile")
public class StudentProfileController {
	private final StudentProfileService service;

	public StudentProfileController(StudentProfileService service) { this.service = service; }

	@GetMapping
	public ResponseEntity<StudentProfileResponse> find(HttpServletRequest request) {
		User user = currentUser(request);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(StudentProfileResponse.from(service.find(user.id(), user.sessionVersion())));
	}

	@PutMapping
	public ResponseEntity<StudentProfileResponse> saveSchool(HttpServletRequest request,
		@RequestBody StudentSchoolUpdateRequest body) {
		if (body == null || body.schoolId() == null) throw new InvalidStudentProfileRequestException();
		User user = currentUser(request);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(StudentProfileResponse.from(service.saveSchool(user.id(), user.sessionVersion(), new SchoolId(body.schoolId()))));
	}

	private User currentUser(HttpServletRequest request) {
		return (User) Objects.requireNonNull(request.getAttribute(AuthenticationFilter.AUTHENTICATED_USER_ATTRIBUTE));
	}
}
