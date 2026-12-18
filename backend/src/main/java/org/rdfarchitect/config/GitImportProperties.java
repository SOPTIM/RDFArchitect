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

package org.rdfarchitect.config;

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.unit.DataSize;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/** The settings of the import of workspaces from Git, {@code git.import} in the configuration. */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "git.import")
public class GitImportProperties {

    private boolean enabled = true;

    /**
     * How long reading a repository may take, from the first request to the Git host on. Stays
     * below the 60 seconds that proxies such as nginx wait for an answer by default.
     */
    private Duration timeout = Duration.ofSeconds(45);

    /** How much a fetch may download, and how large the imported files may be together. */
    private DataSize maxSize = DataSize.ofMegabytes(500);

    /** The Git hosts the import may connect to, also through redirects. Empty: every host. */
    private List<String> allowedHosts = new ArrayList<>();
}
