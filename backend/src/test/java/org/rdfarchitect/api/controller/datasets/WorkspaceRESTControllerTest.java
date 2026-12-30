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
import org.rdfarchitect.api.controller.Response;
import org.rdfarchitect.api.dto.workspace.WorkspaceDTO;
import org.rdfarchitect.services.select.ListDatasetsUseCase;
import org.rdfarchitect.services.update.dataset.CreateDatasetUseCase;
import org.rdfarchitect.services.update.dataset.DeleteDatasetUseCase;
import org.rdfarchitect.services.update.dataset.RenameDatasetUseCase;
import org.springframework.http.HttpHeaders;

import java.util.List;

class WorkspaceRESTControllerTest {

    private ListDatasetsUseCase listDatasetsUseCase;
    private CreateDatasetUseCase createDatasetUseCase;
    private DeleteDatasetUseCase deleteDatasetUseCase;
    private RenameDatasetUseCase renameDatasetUseCase;
    private WorkspaceRESTController controller;

    @BeforeEach
    void setUp() {
        listDatasetsUseCase = mock(ListDatasetsUseCase.class);
        createDatasetUseCase = mock(CreateDatasetUseCase.class);
        deleteDatasetUseCase = mock(DeleteDatasetUseCase.class);
        renameDatasetUseCase = mock(RenameDatasetUseCase.class);
        controller =
                new WorkspaceRESTController(
                        listDatasetsUseCase,
                        createDatasetUseCase,
                        deleteDatasetUseCase,
                        renameDatasetUseCase);
    }

    @Test
    void listDatasets_returnsValueFromUseCase() {
        var dataset1 = new WorkspaceDTO("dataset-a", false, List.of(), List.of(), null);
        var dataset2 = new WorkspaceDTO("dataset-b", false, List.of(), List.of(), null);
        when(listDatasetsUseCase.listDatasets()).thenReturn(List.of(dataset1, dataset2));

        var result = controller.listDatasets(HttpHeaders.ORIGIN);

        assertThat(result).containsExactly(dataset1, dataset2);
        verify(listDatasetsUseCase).listDatasets();
    }

    @Test
    void createDataset_invokesUseCaseAndReturnsSuccess() {
        var response = controller.createDataset(HttpHeaders.ORIGIN, "dataset-a");

        assertThat(response).isEqualTo(Response.SUCCESS);
        verify(createDatasetUseCase).createDataset("dataset-a");
    }

    @Test
    void renameDataset_invokesUseCaseAndReturnsSuccess() {
        var response = controller.renameDataset(HttpHeaders.ORIGIN, "dataset-a", "dataset-b");

        assertThat(response).isEqualTo(Response.SUCCESS);
        verify(renameDatasetUseCase).renameDataset("dataset-a", "dataset-b");
    }

    @Test
    void deleteDataset_invokesUseCaseAndReturnsSuccess() {
        var response = controller.deleteDataset(HttpHeaders.ORIGIN, "dataset-a");

        assertThat(response).isEqualTo(Response.SUCCESS);
        verify(deleteDatasetUseCase).deleteDataset("dataset-a");
    }
}
