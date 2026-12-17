package sales_agent;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.PropertySource;
import org.springframework.test.context.ActiveProfiles;

import java.util.Locale;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class EnvLocalPropertySourceIsolationTests {

    @Autowired
    private ConfigurableEnvironment environment;

    @Test
    void testProfileDoesNotLoadEnvLocalPropertySource() {
        assertThat(environment.getActiveProfiles()).contains("test");

        assertThat(StreamSupport.stream(environment.getPropertySources().spliterator(), false)
                .map(PropertySource::getName)
                .map(name -> name.toLowerCase(Locale.ROOT)))
                .noneMatch(name -> name.contains(".env.local"));
    }
}
