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
import { flushSync } from "svelte";

/**
 * Drives the first combo box input inside a target the way a user does.
 * @param {function(): HTMLElement} getTarget Returns the element the component is mounted in
 * @returns {Object} Functions to read the input, type, leave the field, open the list and read its options
 */
export function comboBoxDriver(getTarget) {
    const input = () => getTarget().querySelector("input");
    return {
        input,
        type(text) {
            input().value = text;
            input().dispatchEvent(new Event("input", { bubbles: true }));
            flushSync();
        },
        blur() {
            input().dispatchEvent(
                new FocusEvent("focusout", { bubbles: true }),
            );
            flushSync();
        },
        openList() {
            input().dispatchEvent(new FocusEvent("focusin", { bubbles: true }));
            flushSync();
        },
        options: () => [...document.querySelectorAll('[role="option"]')],
    };
}
