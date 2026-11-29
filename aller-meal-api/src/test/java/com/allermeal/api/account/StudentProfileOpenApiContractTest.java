package com.allermeal.api.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.allermeal.api.openapi.OpenApiConfiguration;
import com.allermeal.application.auth.RefreshService;
import com.allermeal.application.port.out.AccessTokenIssuer;
import com.allermeal.application.port.out.UserRepository;
import com.allermeal.application.student.StudentProfileService;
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

@WebMvcTest(controllers = StudentProfileController.class)
@AutoConfigureMockMvc(addFilters = false)
@Import(OpenApiConfiguration.class)
@EnableConfigurationProperties(SpringDocConfigProperties.class)
@ImportAutoConfiguration(classes = {SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class, MultipleOpenApiSupportConfiguration.class})
final class StudentProfileOpenApiContractTest {
	@Autowired MockMvc mvc;
	@MockitoBean StudentProfileService service;
	@MockitoBean AccessTokenIssuer issuer;
	@MockitoBean UserRepository users;
	@MockitoBean RefreshService refresh;
	@MockitoBean StringRedisTemplate redis;
	@MockitoBean java.time.Clock clock;

	@Test void memberDocumentContainsSchoolOnlyStudentContract() throws Exception {
		mvc.perform(get("/v3/api-docs/member"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile'].get.operationId").value("getStudentProfile"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile'].put.operationId").value("saveStudentSchool"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile'].put.security[1].accessCookieAuth").isArray())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile'].put.security[1].csrfHeader").isArray())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile'].put.responses['404']").exists())
			.andExpect(jsonPath("$.components.schemas.StudentSchoolUpdateRequest.properties.schoolId").exists())
			.andExpect(jsonPath("$.components.schemas.StudentSchoolUpdateRequest.properties.name").doesNotExist())
			.andExpect(jsonPath("$.components.schemas.StudentProfileResponse.properties.school.oneOf[0].$ref").value("#/components/schemas/StudentSchoolResponse"))
			.andExpect(jsonPath("$.components.schemas.StudentProfileResponse.properties.school.oneOf[1].type").value("null"))
			.andExpect(jsonPath("$.components.schemas.StudentProfileResponse.properties.childId").doesNotExist());
	}
}
