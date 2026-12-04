package com.javanix.portal.testkit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Full-stack test on real Postgres, an OIDC stub and MockMvc. An app builds its own {@code @IntegrationTest} on it and
 * adds the fixtures:
 * <pre>{@code
 * @Target(TYPE) @Retention(RUNTIME)
 * @PortalIntegrationTest
 * @Import(TestInfra.class)   // the app's TestUsers and the like
 * public @interface IntegrationTest { }
 * }</pre>
 * Every class using it shares one cached Spring context, so do not add per-class configuration to it. Test data is never
 * cleaned up; ids are random, so assert on your own users' rows only.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import({PortalTestInfra.class, TestPostgres.class})
public @interface PortalIntegrationTest {
}
