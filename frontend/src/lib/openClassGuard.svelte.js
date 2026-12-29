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

import { untrack } from "svelte";

import { holdsUnappliedEdits } from "$lib/desktop/desktopSession.svelte.js";
import { eventStack } from "$lib/eventhandling/closeEventManager.svelte.js";
import { editorState } from "$lib/sharedState.svelte.js";

import { beforeNavigate } from "$app/navigation";

/**
 * Asks about unsaved class edits whenever a new selection closes the class editor or opens another
 * class in it, whatever changed the selection. The selection stays as it was until the user
 * decides to go on.
 *
 * Must be called while the component around the class editor initialises: its effect takes the
 * selection back before the class editor sees the new one.
 */
export function keepClassWithUnsavedEditsOpen() {
    let openClass = null;
    let openClassMoves = 0;
    let restoreSelection = null;

    // The browser's Back leaves the focus in the field. The check makes a selection field hand over
    // its typed text before the class editor, which registers later, decides whether to ask.
    beforeNavigate(() => void holdsUnappliedEdits());

    $effect.pre(() => {
        const selectedClass = editorState.getOpenClass();
        const applySelection = editorState.rememberSelection();
        untrack(() => {
            if (
                openClass &&
                !isSameClass(openClass, selectedClass) &&
                editorState.openClassMoves === openClassMoves &&
                holdsUnappliedEdits()
            ) {
                restoreSelection();
                eventStack.guardAction(applySelection);
                return;
            }
            openClass = selectedClass;
            openClassMoves = editorState.openClassMoves;
            restoreSelection = applySelection;
        });
    });
}

/**
 * Whether the class editor shows the same class in the same schema. Without a selected schema, a
 * merged class is shown in the schema the editor chose.
 */
function isSameClass(before, after) {
    const { activeSchemaName } = editorState.openClassOccurrences.getValue();
    const describe = openClass =>
        JSON.stringify({
            ...openClass,
            schemaName: openClass?.schemaName ?? activeSchemaName,
        });
    return describe(before) === describe(after);
}
