import apiClient from './apiClient';

// Loads the choices for select fields from the backend. Each source returns [{ value, label }].
// A source is only used on pages where the signed-in role may read it.

async function fetchAll(url, params = {}) {
  const { data } = await apiClient.get(url, { params: { size: 200, active: true, ...params } });
  return Array.isArray(data) ? data : data.content ?? [];
}

export const OPTION_SOURCES = {
  products: async () => (await fetchAll('/products')).map((p) => ({ value: String(p.id), label: `${p.sku} – ${p.name}` })),

  categories: async () => (await fetchAll('/reference/product-categories'))
    .map((c) => ({ value: String(c.id), label: c.name })),

  units: async () => (await fetchAll('/reference/units'))
    .map((u) => ({ value: String(u.id), label: `${u.code} – ${u.name}` })),

  // Raw and packaging materials share one list. The value encodes the item type for the BOM API.
  materials: async () => {
    const [raw, packaging] = await Promise.all([fetchAll('/raw-materials'), fetchAll('/packaging-materials')]);
    return [
      ...raw.map((m) => ({ value: `RAW_MATERIAL:${m.id}`, label: `${m.sku} – ${m.name} (raw)` })),
      ...packaging.map((m) => ({ value: `PACKAGING_MATERIAL:${m.id}`, label: `${m.sku} – ${m.name} (packaging)` })),
    ];
  },
};
