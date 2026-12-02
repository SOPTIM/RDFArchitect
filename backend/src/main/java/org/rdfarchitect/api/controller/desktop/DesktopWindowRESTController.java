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

package org.rdfarchitect.api.controller.desktop;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.desktop.DesktopStatusDTO;
import org.rdfarchitect.services.desktop.ReportWindowClosedUseCase;
import org.rdfarchitect.services.desktop.ReportWindowOpenUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** The windows of the desktop app, which keep it running. */
@RestController
@RequestMapping("api/desktop/windows")
@Profile("desktop")
@RequiredArgsConstructor
public class DesktopWindowRESTController {

    private static final String TAG = "desktop";

    private static final Logger logger = LoggerFactory.getLogger(DesktopWindowRESTController.class);

    private final ReportWindowClosedUseCase reportWindowClosedUseCase;
    private final ReportWindowOpenUseCase reportWindowOpenUseCase;

    @Operation(
            summary = "Window heartbeat",
            description =
                    "Tells the desktop app that a window is still open, and answers which workspaces"
                            + " of the session hold unsaved changes. The app shuts down once no"
                            + " window has sent one for a while. Only in the desktop app.",
            tags = {TAG})
    @PostMapping("/{windowId}/heartbeat")
    public DesktopStatusDTO reportWindowOpen(
            @Parameter(description = "An id the window chose for itself.") @PathVariable
                    String windowId) {
        logger.debug("Received POST request: \"/api/desktop/windows/{{}}/heartbeat\".", windowId);
        return reportWindowOpenUseCase.reportWindowOpen(windowId);
    }

    @Operation(
            summary = "Window closed",
            description =
                    "Tells the desktop app that a window has closed or is reloading. Only in the"
                            + " desktop app.",
            tags = {TAG})
    @PostMapping("/{windowId}/goodbye")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reportWindowClosed(@PathVariable String windowId) {
        logger.debug("Received POST request: \"/api/desktop/windows/{{}}/goodbye\".", windowId);
        reportWindowClosedUseCase.reportWindowClosed(windowId);
    }
}
