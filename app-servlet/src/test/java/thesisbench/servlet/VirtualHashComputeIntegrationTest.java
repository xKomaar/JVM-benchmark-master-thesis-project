package thesisbench.servlet;

import org.springframework.test.context.ActiveProfiles;

@ActiveProfiles("virtual")
class VirtualHashComputeIntegrationTest extends AbstractHashComputeServletIntegrationTest {

    @Override
    protected String expectedThreadModel() {
        return "virtual";
    }
}
