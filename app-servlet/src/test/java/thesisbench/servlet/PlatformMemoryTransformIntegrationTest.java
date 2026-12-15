package thesisbench.servlet;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("platform")
class PlatformMemoryTransformIntegrationTest extends AbstractMemoryTransformServletIntegrationTest {

    @Override
    protected String expectedThreadModel() {
        return "platform";
    }
}
