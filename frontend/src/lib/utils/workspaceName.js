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
 * What a workspace may be called, and what to call one made from a file.
 *
 * A workspace name becomes part of a URL, so the characters that would end it early or start a
 * fragment are the ones it cannot hold.
 */

const INVALID_CHARACTERS = /[/\\?#]/;

/** Whether the name holds a character a workspace cannot be called by. */
export function hasInvalidCharacters(name) {
    return INVALID_CHARACTERS.test(name ?? "");
}

/**
 * The workspace name a file suggests: its name without the path and without the extension, with
 * anything a workspace cannot be called by replaced.
 *
 * @param {string} fileName the name or path of the file
 * @returns {string} the suggested name
 */
export function workspaceNameFrom(fileName) {
    const fileNameOnly = lastSegment(fileName);
    const lastDot = fileNameOnly.lastIndexOf(".");
    const base = lastDot > 0 ? fileNameOnly.slice(0, lastDot) : fileNameOnly;
    return withValidCharacters(base);
}

/**
 * Suggests the name of a workspace imported from Git: the last folder of the path, or the name of
 * the repository if the path is empty.
 *
 * @param {string} repositoryUrl the clone URL of the repository
 * @param {string} path the folder in the repository
 * @returns {string} the suggested name, empty if neither gives one
 */
export function workspaceNameFromGit(repositoryUrl, path) {
    const folder = lastSegment(path);
    const name =
        folder || lastSegment(urlPath(repositoryUrl)).replace(/\.git$/i, "");
    return withValidCharacters(name);
}

function lastSegment(path) {
    return (
        (path ?? "")
            .split(/[\\/]/)
            .filter(segment => !["", ".", ".."].includes(segment.trim()))
            .pop() ?? ""
    );
}

function urlPath(url) {
    try {
        return decodeURIComponent(new URL(url.trim()).pathname);
    } catch {
        return "";
    }
}

function withValidCharacters(name) {
    return name.replace(new RegExp(INVALID_CHARACTERS, "g"), "_").trim();
}
