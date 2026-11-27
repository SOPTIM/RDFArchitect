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

import { describe, expect, test } from "vitest";

import { ownsKeyboardInput } from "../../src/lib/eventhandling/keyboardTargets.js";

/** Builds `<parent class="..."><child></child></parent>` and returns the child. */
function inside(parentClass, childTag = "div") {
    const parent = document.createElement("div");
    parent.className = parentClass;
    const child = document.createElement(childTag);
    parent.appendChild(child);
    return child;
}

describe("ownsKeyboardInput", () => {
    test("ownsKeyboardInput_formControl_returnsTrue", () => {
        for (const tag of ["input", "textarea", "select"]) {
            expect(ownsKeyboardInput(document.createElement(tag))).toBe(true);
        }
    });

    test("ownsKeyboardInput_contentEditable_returnsTrue", () => {
        const element = document.createElement("div");
        // jsdom never computes isContentEditable, so the browser's answer is stood in for.
        Object.defineProperty(element, "isContentEditable", { value: true });

        expect(ownsKeyboardInput(element)).toBe(true);
    });

    test("ownsKeyboardInput_plainElement_returnsFalse", () => {
        expect(ownsKeyboardInput(document.createElement("div"))).toBe(false);
        expect(ownsKeyboardInput(document.createElement("button"))).toBe(false);
    });

    test("ownsKeyboardInput_noElement_returnsFalse", () => {
        expect(ownsKeyboardInput(null)).toBe(false);
        expect(ownsKeyboardInput(window)).toBe(false);
    });

    // The editor's focus host is a bare div when `editContext` is on, so only its place in the
    // editor shows that a key press there is typing rather than a shortcut.
    test("ownsKeyboardInput_insideMonacoEditor_returnsTrue", () => {
        expect(ownsKeyboardInput(inside("monaco-editor vs"))).toBe(true);
        expect(ownsKeyboardInput(inside("monaco-editor", "textarea"))).toBe(
            true,
        );
    });

    test("ownsKeyboardInput_monacoContextMenu_returnsTrue", () => {
        // Drawn in a shadow root hanging off the editor, the menu's key presses reach the page as
        // ones on that root's host.
        const host = inside("monaco-editor");
        host.className = "shadow-root-host";
        expect(ownsKeyboardInput(host)).toBe(true);
        // Without a shadow root, as on iOS, Monaco draws the menu next to the editor.
        expect(ownsKeyboardInput(inside("monaco-menu"))).toBe(true);
    });
});
