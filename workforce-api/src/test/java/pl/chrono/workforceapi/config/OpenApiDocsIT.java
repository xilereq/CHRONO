package pl.chrono.workforceapi.config;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import pl.chrono.usermanager.api.I_ManagerDelegationService;
import pl.chrono.usermanager.security.JwtService;
import pl.chrono.usermanager.service.AuthService;
import pl.chrono.workforceapi.TestApiConfig;
import pl.chrono.workforceapi.controller.ManagerDelegationController;

@WebMvcTest(ManagerDelegationController.class)
@Import({TestApiConfig.class, OpenApiConfig.class})
@AutoConfigureMockMvc(addFilters = false)
@ImportAutoConfiguration({SpringDocConfiguration.class, SpringDocConfigProperties.class,
    SpringDocWebMvcConfiguration.class})
class OpenApiDocsIT {

  @Autowired
  private MockMvc mockMvc;

  @MockitoBean
  private I_ManagerDelegationService delegationService;
  @MockitoBean
  private AuthService authService;
  @MockitoBean
  private JwtService jwtService;
  @MockitoBean
  private UserDetailsService userDetailsService;

  @Test
  void specDescribesDelegationEndpointsWithBearerAuth() throws Exception {
    mockMvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.info.title").value("CHRONO Workforce API"))
        .andExpect(jsonPath("$.components.securitySchemes.bearerAuth.scheme").value("bearer"))
        .andExpect(jsonPath("$.paths['/api/delegations'].post.summary").value("Create a delegation"))
        .andExpect(jsonPath("$.paths['/api/delegations'].post.responses['409']").exists())
        .andExpect(jsonPath("$.paths['/api/delegations/{delegationId}/revoke'].patch").exists())
        .andExpect(jsonPath("$.paths['/api/delegations/given'].get.parameters[*].name")
            .value(not(hasItem("Authorization"))));
  }
}
