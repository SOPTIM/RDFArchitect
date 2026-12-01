// The result list has no role of its own; it is the only scroll container of the search bar.
const RESULT_LIST = '.overflow-y-auto';
// The text box of the search; its parent also holds the result list.
const SEARCH_FIELD = '#query-string';

/**
 * Types a text into the search field in the toolbar and waits for the results.
 * @param {import('@playwright/test').Page} page the page
 * @param {string} text the search text, at least three characters
 * @returns {Promise<import('@playwright/test').Locator>} the list of results
 */
export async function search(page, text) {
  const field = page.locator(SEARCH_FIELD);
  await field.fill(text);
  const results = field.locator('..').locator(RESULT_LIST);
  await results.getByRole('button').first().waitFor();
  await page.waitForLoadState('networkidle');
  return results;
}

/**
 * Removes results that repeat an earlier result in the browser only, e.g. a class that the search
 * lists once per stereotype.
 * @param {import('@playwright/test').Locator} results the list of results
 * @returns {Promise<void>}
 */
export async function hideRepeatedResults(results) {
  await results.getByRole('button').evaluateAll(rows => {
    const seen = new Set();
    for (const row of rows) {
      if (seen.has(row.innerText)) {
        row.style.display = 'none';
      }
      seen.add(row.innerText);
    }
  });
}

/**
 * Returns the search field and its list of results, e.g. to take a screenshot of both.
 * @param {import('@playwright/test').Page} page the page
 * @returns {import('@playwright/test').Locator} the field and the results
 */
export function searchArea(page) {
  // The form around the text box holds the whole search bar, with its scope picker and button.
  const searchBar = page.locator('form', { has: page.locator(SEARCH_FIELD) });
  return searchBar.or(searchBar.locator(RESULT_LIST));
}
