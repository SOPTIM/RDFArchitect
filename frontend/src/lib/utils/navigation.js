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
 * Returns whether a navigation opens another page of the app. Reloading or closing the window does
 * not.
 *
 * @param {import("@sveltejs/kit").BeforeNavigate} navigation
 * @returns {boolean}
 */
export function leavesForAnotherPage({ from, to }) {
    return !!to && to.url.pathname !== from?.url.pathname;
}
