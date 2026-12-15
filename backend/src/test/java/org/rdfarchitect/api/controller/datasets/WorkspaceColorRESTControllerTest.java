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

package org.rdfarchitect.api.controller.datasets;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.rdfarchitect.api.dto.workspace.WorkspaceColorDataDTO;
import org.rdfarchitect.services.workspace.WorkspaceColorUseCase;
import org.springframework.http.HttpHeaders;

import java.util.Map;

class WorkspaceColorRESTControllerTest {

    private WorkspaceColorUseCase colorUseCase;
    private WorkspaceColorRESTController controller;

    @BeforeEach
    void setUp() {
        colorUseCase = mock(WorkspaceColorUseCase.class);
        controller = new WorkspaceColorRESTController(colorUseCase);
    }

    @Test
    void getWorkspaceColors_validDataset_returnsDTOFromUseCase() {
        var expectedDTO = new WorkspaceColorDataDTO(Map.of("graph-a", "#ff0000"));
        when(colorUseCase.getWorkspaceColors("my-dataset")).thenReturn(expectedDTO);

        var result = controller.getWorkspaceColors(HttpHeaders.ORIGIN, "my-dataset");

        assertThat(result).isEqualTo(expectedDTO);
        verify(colorUseCase).getWorkspaceColors("my-dataset");
    }

    @Test
    void updateWorkspaceColors_validColorData_invokesUseCase() {
        var colorData = new WorkspaceColorDataDTO(Map.of("graph-a", "#00ff00"));

        controller.updateWorkspaceColors(HttpHeaders.ORIGIN, "my-dataset", colorData);

        verify(colorUseCase).replaceWorkspaceColors("my-dataset", colorData);
    }
}
