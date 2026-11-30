/*
 *    Copyright (c) 2024-2026 SOPTIM AG
 *
 *    Licensed under the Apache License, Version 2.0 (the "License");
 *    you may not use this file except in compliance with the License.
 *    You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 *    Unless required by applicable law or agreed to in writing, software
 *    distributed under the License is distributed on an "AS IS" BASIS,
 *    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *    See the License for the specific language governing permissions and
 *    limitations under the License.
 */

/**
 * The File System Access handle of the file each workspace was opened from or last saved to, so
 * Save writes to it without asking. Kept in memory, by workspace id rather than name: the id stays
 * through renames and is never reused.
 */
const handles = new Map();

export const workspaceFiles = {
    /**
     * Returns the file handle of the workspace.
     *
     * @param {string | null | undefined} workspaceId
     * @returns {FileSystemFileHandle | undefined}
     */
    get(workspaceId) {
        return workspaceId ? handles.get(workspaceId) : undefined;
    },

    /**
     * Remembers the file handle of the workspace.
     *
     * @param {string | null | undefined} workspaceId
     * @param {FileSystemFileHandle | null} handle
     */
    remember(workspaceId, handle) {
        if (workspaceId && handle) {
            handles.set(workspaceId, handle);
        }
    },
};
