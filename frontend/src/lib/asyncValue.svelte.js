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

import { forceReloadTrigger } from "$lib/sharedState.svelte.js";

/**
 * Loads a value for the key returned by `getKey` and reloads it whenever the
 * key changes or `reloadTrigger` fires, by default on every global reload.
 * `current` stays null until the loaded value belongs to the current key, so a
 * value of a previous key is never shown. `failed` tells whether loading for
 * the current key failed.
 *
 * Must be called while a component initialises, since it installs an effect.
 *
 * @template K, V
 * @param {() => K} getKey key to load for; null or undefined loads nothing
 * @param {(key: K) => Promise<V>} load
 * @param {{ subscribe: () => unknown }} [reloadTrigger] reloads the value when it fires
 * @returns {{ current: V | null, failed: boolean }}
 */
export function asyncValue(getKey, load, reloadTrigger = forceReloadTrigger) {
    let value = $state(null);
    let valueKey = $state(null);
    let failed = $state(false);
    let latestRequest = 0;

    $effect(() => {
        reloadTrigger.subscribe();
        const key = getKey();
        const request = ++latestRequest;
        if (key === null || key === undefined) {
            value = null;
            valueKey = null;
            failed = false;
            return;
        }
        untrack(async () => {
            try {
                const loaded = await load(key);
                if (request !== latestRequest) {
                    return;
                }
                value = loaded;
                valueKey = key;
                failed = false;
            } catch (err) {
                if (request !== latestRequest) {
                    return;
                }
                console.error("Failed to load value for", key, err);
                value = null;
                valueKey = key;
                failed = true;
            }
        });
    });

    return {
        get current() {
            return valueKey === getKey() ? value : null;
        },
        get failed() {
            return failed && valueKey === getKey();
        },
    };
}
