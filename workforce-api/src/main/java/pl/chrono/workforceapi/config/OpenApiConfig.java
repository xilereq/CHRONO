package pl.chrono.workforceapi.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

/**
 * OpenAPI description served at {@code /v3/api-docs} and Swagger UI at {@code /swagger-ui.html}.
 */
@Configuration
public class OpenApiConfig {

  static final String BEARER_SCHEME = "bearerAuth";

  @Bean
  public OpenAPI chronoOpenApi() {
    return new OpenAPI()
        .info(new Info()
            .title("CHRONO Workforce API")
            .version("v1")
            .description("Working time, leave, delegation and reporting API. "
                + "Log in via POST /api/auth/login and paste the returned "
                + "access token into Authorize."))
        .components(new Components().addSecuritySchemes(BEARER_SCHEME, new SecurityScheme()
            .type(SecurityScheme.Type.HTTP)
            .scheme("bearer")
            .bearerFormat("JWT")))
        .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
  }

  /**
   * Controllers read the token from an explicit {@code Authorization} header parameter. The bearer
   * scheme above already sends it, so the duplicate parameter is hidden from the generated spec.
   */
  @Bean
  public OperationCustomizer hideAuthorizationHeader() {
    return (operation, handlerMethod) -> {
      if (operation.getParameters() != null) {
        operation.getParameters().removeIf(p ->
            "header".equals(p.getIn()) && HttpHeaders.AUTHORIZATION.equalsIgnoreCase(p.getName()));
      }
      return operation;
    };
  }
}
