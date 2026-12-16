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

package org.rdfarchitect.api.dto.dl;

import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.UUID;

/**
 * Layout data of several kinds of elements of a diagram that a single user action changed together,
 * e.g. the classes and edges after moving classes or after the automatic layout. Every part is
 * optional and only the elements sent are updated.
 */
@Data
@NoArgsConstructor
public class DiagramLayoutDTO {

    private List<ClassPositionDTO> classes;

    private List<EdgeLayoutDTO> edges;

    /**
     * Whether {@link #edges} holds every edge the frontend shows, e.g. after the automatic layout.
     * The stored points of any other edge of the diagram, i.e. one hidden by a filter, are deleted
     * then, so it is drawn straight once it is shown again instead of along the old layout.
     */
    private boolean allEdges;

    private List<LabelPositionDTO> labels;

    /**
     * Whether the editor sends this layout on its own, without the user changing anything, e.g. the
     * default loop of a new self-association. It is stored without a step in the history, so it can
     * neither be undone nor take the redo step of an undo away.
     */
    private boolean automatic;

    /**
     * The layout action the user started, which names the step in the history. Without it, the step
     * is named after what was moved.
     */
    private Action action;

    /**
     * The classes the {@link #action} was started on, e.g. the classes whose edges are rerouted.
     */
    private List<UUID> actionClasses;

    /** A layout action the user can start, see {@link #action}. */
    public enum Action {
        REROUTE_EDGE,
        REROUTE_ALL_EDGES,
        LAYOUT_CLASSES,
        RESET_LAYOUT
    }
}
