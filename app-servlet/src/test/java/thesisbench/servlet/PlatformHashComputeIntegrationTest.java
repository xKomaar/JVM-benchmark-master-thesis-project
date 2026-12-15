package thesisbench.servlet;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("platform")
class PlatformHashComputeIntegrationTest extends AbstractHashComputeServletIntegrationTest {

    @Override
    protected String expectedThreadModel() {
        return "platform";
    }
}
