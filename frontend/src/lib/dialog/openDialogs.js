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
 * Whether a dialog is open. Monaco's find widget is part of its editor and does not count, although
 * it has the role of a dialog and stays in the page after it was closed.
 *
 * @returns {boolean} true while at least one dialog is on screen
 */
export function isDialogOpen() {
    const dialogs =
        globalThis.document?.querySelectorAll(
            '[role="dialog"], [role="alertdialog"]',
        ) ?? [];
    return [...dialogs].some(dialog => !dialog.closest(".monaco-editor"));
}
