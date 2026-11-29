package com.allermeal.api.account;

import com.allermeal.api.account.request.StudentAllergenUpdateRequest;
import com.allermeal.api.account.response.StudentAllergenResponse;
import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.application.student.InvalidStudentAllergenRequestException;
import com.allermeal.application.student.StudentAllergenService;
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
@RequestMapping("/api/v1/account/student-profile/allergens")
public class StudentAllergenController {
	private final StudentAllergenService service;

	public StudentAllergenController(StudentAllergenService service) { this.service = service; }

	@GetMapping
	public ResponseEntity<StudentAllergenResponse> find(HttpServletRequest request) {
		User user = currentUser(request);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(StudentAllergenResponse.from(service.find(user.id(), user.sessionVersion())));
	}

	@PutMapping
	public ResponseEntity<StudentAllergenResponse> replace(HttpServletRequest request,
		@RequestBody StudentAllergenUpdateRequest body) {
		if (body == null) throw new InvalidStudentAllergenRequestException();
		User user = currentUser(request);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(StudentAllergenResponse.from(service.replace(user.id(), user.sessionVersion(), body.status(), body.allergenCodes())));
	}

	private User currentUser(HttpServletRequest request) {
		return (User) Objects.requireNonNull(request.getAttribute(AuthenticationFilter.AUTHENTICATED_USER_ATTRIBUTE));
	}
}
