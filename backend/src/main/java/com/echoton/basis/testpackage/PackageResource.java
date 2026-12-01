package com.echoton.basis.testpackage;

import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;

/** Metadata of the loaded package and update hints. */
@Path("/api/package")
public class PackageResource {

    @Inject
    PackageHolder packageHolder;

    public record PackageInfo(String name, String version, String runtime, String runtimeVersion, List<String> warnings) {
    }

    @GET
    @Produces(MediaType.APPLICATION_JSON)
    public PackageInfo testPackage() {
        TestPackage p = packageHolder.testPackage();
        return new PackageInfo(p.name(), p.version(), p.runtime(), packageHolder.runtimeVersion(), packageHolder.undoWarnings());
    }
}
