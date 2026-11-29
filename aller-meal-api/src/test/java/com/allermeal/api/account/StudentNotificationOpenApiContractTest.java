package com.allermeal.api.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.allermeal.api.openapi.OpenApiConfiguration;
import com.allermeal.application.auth.RefreshService;
import com.allermeal.application.port.out.AccessTokenIssuer;
import com.allermeal.application.port.out.UserRepository;
import com.allermeal.application.student.StudentNotificationHistoryService;
import com.allermeal.application.student.StudentNotificationPreferenceService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;

@WebMvcTest(controllers = {StudentNotificationPreferenceController.class, StudentNotificationHistoryController.class})
@AutoConfigureMockMvc(addFilters = false)
@Import(OpenApiConfiguration.class)
@EnableConfigurationProperties(SpringDocConfigProperties.class)
@ImportAutoConfiguration(classes = {SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class, MultipleOpenApiSupportConfiguration.class})
final class StudentNotificationOpenApiContractTest {
	@Autowired MockMvc mvc;
	@MockitoBean StudentNotificationPreferenceService preferences;
	@MockitoBean StudentNotificationHistoryService history;
	@MockitoBean AccessTokenIssuer issuer;
	@MockitoBean UserRepository users;
	@MockitoBean RefreshService refresh;
	@MockitoBean StringRedisTemplate redis;
	@MockitoBean java.time.Clock clock;

	@Test void memberContractExposesStudentPreferenceAndSelfHistoryWithoutChildIdentifier() throws Exception {
		mvc.perform(get("/v3/api-docs/member"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/notification-preference'].get.operationId")
				.value("getStudentNotificationPreference"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/notification-preference'].put.operationId")
				.value("updateStudentNotificationPreference"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/notification-preference'].put.responses['409']").exists())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/notifications'].get.operationId")
				.value("getStudentNotificationHistory"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/notifications'].get.responses['409']").exists())
			.andExpect(jsonPath("$.components.schemas.StudentNotificationPreferenceResponse.properties.childId").doesNotExist())
			.andExpect(jsonPath("$.components.schemas.StudentNotificationPreferenceUpdateRequest.required",
				org.hamcrest.Matchers.containsInAnyOrder("emailEnabled", "notificationTime", "timezone")));
	}
}
