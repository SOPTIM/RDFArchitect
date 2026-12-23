<!--
  -    Copyright (c) 2024-2026 SOPTIM AG
  -
  -    Licensed under the Apache License, Version 2.0 (the "License");
  -    you may not use this file except in compliance with the License.
  -    You may obtain a copy of the License at
  -
  -        http://www.apache.org/licenses/LICENSE-2.0
  -
  -    Unless required by applicable law or agreed to in writing, software
  -    distributed under the License is distributed on an "AS IS" BASIS,
  -    WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
  -    See the License for the specific language governing permissions and
  -    limitations under the License.
  -
  -->

<script>
    import TreeChevron from "$lib/components/TreeChevron.svelte";

    let {
        /** Nodes have a unique id, a name and a list of child nodes. */
        nodes,
        expanded = $bindable(new Set()),
        childrenOf = node => node.children,
        /** Items are shown before child nodes and count towards the page size. */
        itemsOf,
        pageSize = Infinity,
        rowClass = () => "hover:bg-background-subtle py-0.5",
        row,
        contents,
    } = $props();

    let pages = $state(1);

    // Walk only the visible nodes. A single node can contain more items than a page.
    const tree = $derived.by(() => {
        const rows = [];
        const stack = [nodes.values()];
        let remaining = pages * pageSize;
        while (stack.length) {
            const { value: node, done } = stack.at(-1).next();
            if (done) {
                stack.pop();
                continue;
            }
            if (remaining === 0) break;
            remaining--;
            const depth = stack.length - 1;
            const nested = childrenOf(node);
            const items = itemsOf(node);
            const expandable = nested.length > 0 || items.length > 0;
            const open = expandable && expanded.has(node.id);
            const visible =
                open && items.length > remaining
                    ? items.slice(0, remaining)
                    : items;
            rows.push({ node, depth, open, expandable, items: visible });
            if (!open) continue;
            remaining -= items.length;
            if (remaining < 0) break;
            if (nested.length) stack.push(nested.values());
        }
        return { rows, more: stack.length > 0 };
    });

    function toggle(id) {
        const next = new Set(expanded);
        if (next.has(id)) next.delete(id);
        else next.add(id);
        expanded = next;
    }
</script>

<ul class="flex flex-col">
    {#each tree.rows as { node, depth, open, expandable, items } (node.id)}
        {@const toggleRow = expandable ? () => toggle(node.id) : undefined}
        <li>
            <div
                class={[
                    "flex items-center gap-1 rounded select-none",
                    rowClass(node),
                ]}
                style:padding-left={Math.min(depth, 12) * 14 + "px"}
            >
                {#if toggleRow}
                    <button
                        type="button"
                        class="-m-1 shrink-0 cursor-pointer p-1"
                        aria-label={`${open ? "Collapse" : "Expand"} ${node.name}`}
                        aria-expanded={open}
                        onclick={toggleRow}
                    >
                        <TreeChevron expanded={open} />
                    </button>
                {:else}
                    <TreeChevron placeholder />
                {/if}
                {@render row(node, open, toggleRow)}
            </div>
            {#if open}
                {@render contents(items, Math.min(depth + 1, 12), node)}
            {/if}
        </li>
    {/each}
</ul>
{#if tree.more}
    <button
        type="button"
        class="text-blue cursor-pointer p-1 text-sm"
        onclick={() => pages++}
    >
        Show more
    </button>
{/if}
