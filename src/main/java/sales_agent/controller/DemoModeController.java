package sales_agent.controller;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class DemoModeController {
    private final Environment environment;

    DemoModeController(Environment environment) {
        this.environment = environment;
    }

    @GetMapping("/api/demo-mode")
    Mode mode() {
        return new Mode(environment.acceptsProfiles(Profiles.of("demo")),
                environment.getProperty("knowledge.rag.enabled", Boolean.class, true),
                "deepseek".equals(environment.getProperty("spring.ai.model.chat", "deepseek")));
    }

    record Mode(boolean demo, boolean ragEnabled, boolean modelEnabled) {
    }
}
