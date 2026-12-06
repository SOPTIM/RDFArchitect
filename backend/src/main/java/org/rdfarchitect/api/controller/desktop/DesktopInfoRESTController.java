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

import lombok.RequiredArgsConstructor;

import org.rdfarchitect.api.dto.desktop.DesktopInfoDTO;
import org.rdfarchitect.services.desktop.GetDesktopInfoUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Identifies the running desktop app. */
@RestController
@RequestMapping("api/desktop")
@Profile("desktop")
@RequiredArgsConstructor
public class DesktopInfoRESTController {

    private static final String TAG = "desktop";

    private static final Logger logger = LoggerFactory.getLogger(DesktopInfoRESTController.class);

    private final GetDesktopInfoUseCase getDesktopInfoUseCase;

    @Operation(
            summary = "Desktop app",
            description = "Identifies the running desktop app. Only in the desktop app.",
            tags = {TAG})
    @GetMapping
    public DesktopInfoDTO getDesktopInfo() {
        logger.info("Received GET request: \"/api/desktop\".");
        var info = getDesktopInfoUseCase.getDesktopInfo();
        logger.info("Sending response to GET request: \"/api/desktop\".");
        return info;
    }
}
