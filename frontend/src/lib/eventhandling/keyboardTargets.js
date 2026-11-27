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
 * Where a key press belongs to what is focused rather than to the application.
 *
 * The global handler in `+layout.svelte` calls `preventDefault()` on anything a shortcut claims,
 * so a target listed here is the difference between typing and triggering a command somewhere
 * else on the page.
 */

/**
 * Widgets that answer for their own keys, matched by class because they are not form controls.
 *
 * `.monaco-editor` covers the code editor and the widgets it renders inside itself: the
 * suggestion list, the find box, and the context menu, whose shadow root hangs off the editor, so a
 * key press in the menu reaches the page from inside the editor. `.monaco-menu` covers the context
 * menu where Monaco draws it without a shadow root, outside the editor, as on iOS.
 */
const SELF_HANDLING = ".monaco-editor, .monaco-menu";

/**
 * Whether the event's target handles its own keyboard input.
 *
 * Monaco's focused element is a plain `div` when `editContext` is on, which is the default, so a
 * tag-name test misses it. Monaco leaves cut, copy and paste to the browser's clipboard events,
 * and `preventDefault()` on Ctrl+C would stop the browser from raising the copy event.
 *
 * @param {EventTarget | null} target the target of a keyboard event
 * @returns {boolean} whether the key press belongs to the target rather than to a shortcut
 */
export function ownsKeyboardInput(target) {
    if (!(target instanceof HTMLElement)) {
        return false;
    }
    return (
        target.isContentEditable ||
        target.tagName === "INPUT" ||
        target.tagName === "TEXTAREA" ||
        target.tagName === "SELECT" ||
        target.closest(SELF_HANDLING) !== null
    );
}
