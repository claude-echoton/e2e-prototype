package com.echoton.basis.scenario;

import com.echoton.basis.testpackage.ReleaseStatus;
import com.echoton.basis.testpackage.PackageHolder;
import com.echoton.basis.testpackage.Reversibility;
import com.echoton.basis.testpackage.Scenario;
import com.echoton.basis.testpackage.Prerequisites;
import com.echoton.basis.testpackage.PrerequisiteCheck;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

@Path("/api/scenarios")
public class ScenarioResource {

    @Inject
    PackageHolder packageHolder;
    @Inject
    PrerequisiteCheck prerequisiteCheck;

    /** A scenario with its availability in this instance; {@code unavailableReason} is {@code null} if available. */
    public record ScenarioView(String id, String title, List<String> path, List<String> tags, String text,
            boolean dataMode, Reversibility reversibility, Prerequisites prerequisites,
            boolean available, String unavailableReason, ReleaseStatus status, boolean outdated) {
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public List<ScenarioView> scenarios() {
        return packageHolder.visibleScenarios().stream().map(this::view).toList();
    }

    private ScenarioView view(Scenario s) {
        String reason = prerequisiteCheck.unavailableReason(s).orElse(null);
        return new ScenarioView(s.id(), s.title(), s.path(), s.tags(), s.text(), s.dataMode(),
                s.reversibility(), s.prerequisites(), reason == null, reason, s.status(), s.outdated());
    }
}
