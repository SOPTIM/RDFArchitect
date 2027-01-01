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

package org.rdfarchitect.context;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import org.rdfarchitect.exception.database.ResourceConflictException;

import java.util.concurrent.ConcurrentHashMap;

@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class SessionContext {

    public static final ThreadLocal<String> sessionID = new ThreadLocal<>();

    private record WorkspaceKey(String sessionId, String name) {}

    // Only the import thread may create the target or delete it on rollback.
    private static final ConcurrentHashMap<WorkspaceKey, Thread> workspaceImports =
            new ConcurrentHashMap<>();

    public static void startWorkspaceImport(String name) {
        var key = new WorkspaceKey(getSessionId(), name);
        if (workspaceImports.putIfAbsent(key, Thread.currentThread()) != null) {
            throw new ResourceConflictException("Workspace " + name + " is being imported");
        }
    }

    public static void endWorkspaceImport(String name) {
        workspaceImports.remove(new WorkspaceKey(getSessionId(), name), Thread.currentThread());
    }

    public static void requireWorkspaceAvailable(String name) {
        var owner = workspaceImports.get(new WorkspaceKey(getSessionId(), name));
        if (owner != null && owner != Thread.currentThread()) {
            throw new ResourceConflictException("Workspace " + name + " is being imported");
        }
    }

    public static void setSessionId(String sessionId) {
        sessionID.set(sessionId);
    }

    public static String getSessionId() {
        var id = sessionID.get();
        return id != null ? id : "default";
    }

    public static void clear() {
        sessionID.remove();
    }
}
