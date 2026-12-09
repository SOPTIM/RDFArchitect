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

/**
 * Settings of the diagram layout that several modules share or that are tuned together, such as the
 * spacing of the full layout. Values that are neither, such as the default label placement or how
 * edges are drawn, stay in their module. All distances are in flow units.
 */

/** Spacing of the full layout with ELK, see elkLayout.js. */
export const LAYOUT_SPACING = {
    /** Space between two classes of the same layer, across the layout direction. */
    classToClass: 60,
    /** Space between two layers of classes, in the layout direction. */
    betweenLayers: 80,
    edgeToClass: 40,
    edgeToEdge: 20,
    edgeToEdgeBetweenLayers: 20,
    /** How far the loop of a self-association reaches above its class. */
    selfLoop: 50,
};
