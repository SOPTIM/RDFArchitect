/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 *
 */

package org.rdfarchitect.desktop;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import io.swagger.v3.oas.annotations.Hidden;

import org.rdfarchitect.config.AppVersionResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;

/**
 * Serves {@code /env.js}, the runtime configuration of the user interface that the frontend's nginx
 * image writes on start, derived here from the backend's own settings.
 */
@RestController
@Profile("desktop")
@Hidden
public class RuntimeConfigController {

    static final MediaType JAVASCRIPT = MediaType.parseMediaType("text/javascript;charset=UTF-8");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String script;

    public RuntimeConfigController(
            AppVersionResolver versionResolver,
            DesktopProperties properties,
            @Value("${snapshots.enabled}") boolean snapshotsEnabled,
            @Value("${git.import.enabled}") boolean gitImportEnabled,
            @Value("${desktop.repository-url:https://github.com/SOPTIM/RDFArchitect}")
                    String repositoryUrl) {
        var config = new LinkedHashMap<String, String>();
        config.put("PUBLIC_BACKEND_URL", "");
        config.put("PUBLIC_APP_VERSION", versionResolver.resolveVersion());
        config.put("PUBLIC_COMMIT_SHA", commitOfBuild());
        config.put("PUBLIC_REPOSITORY_URL", repositoryUrl);
        config.put("PUBLIC_DEPLOYMENT_ENVIRONMENT", "Desktop");
        config.put("PUBLIC_DESKTOP", "true");
        config.put(
                "PUBLIC_DESKTOP_HEARTBEAT_SECONDS",
                Long.toString(properties.getHeartbeatInterval().toSeconds()));
        config.put("PUBLIC_SHARE_SNAPSHOT_ENABLED", Boolean.toString(snapshotsEnabled));
        config.put("PUBLIC_GIT_IMPORT_ENABLED", Boolean.toString(gitImportEnabled));
        this.script = render(config);
    }

    @GetMapping(value = "/env.js")
    public ResponseEntity<String> runtimeConfig() {
        return ResponseEntity.ok()
                .contentType(JAVASCRIPT)
                .cacheControl(CacheControl.noStore())
                .body(script);
    }

    private static String render(Map<String, String> config) {
        try {
            return "window.__RDFARCHITECT_CONFIG__ = " + MAPPER.writeValueAsString(config) + ";\n";
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String commitOfBuild() {
        try (InputStream in =
                RuntimeConfigController.class
                        .getClassLoader()
                        .getResourceAsStream("git.properties")) {
            if (in == null) {
                return "";
            }
            var properties = new Properties();
            properties.load(in);
            return properties.getProperty("git.commit.id.abbrev", "");
        } catch (IOException _) {
            return "";
        }
    }
}
