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

import lombok.Getter;
import lombok.Setter;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * Settings of the desktop app. The timings decide when the backend concludes that every browser
 * window is gone and shuts itself down.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "desktop")
public class DesktopProperties {

    /** A Spring resource location; {@code file:../frontend/build/} serves a local build. */
    private String userInterface = "classpath:/rdfarchitect-web/";

    /** Set by the launcher; without it no unsaved workspaces are kept between runs. */
    private String dataDirectory;

    /** How often unsaved workspaces are written to the data directory. */
    private Duration recoveryInterval = Duration.ofMinutes(2);

    private boolean exitWhenClosed = true;

    /** Handed to the user interface. */
    private Duration heartbeatInterval = Duration.ofSeconds(10);

    /**
     * How long a window may stay silent before it counts as closed. Long, because a closing window
     * says goodbye, and browsers throttle or freeze the timers of hidden ones.
     */
    private Duration clientTimeout = Duration.ofMinutes(30);

    /** How long to wait after the last goodbye, for a reloading window to come back. */
    private Duration closeGrace = Duration.ofSeconds(15);

    private Duration startupTimeout = Duration.ofMinutes(5);
}
