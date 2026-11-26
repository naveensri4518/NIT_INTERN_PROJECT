import { ROLES } from './roles';
import { INDIAN_STATES, stateNameForCode } from './indianStates';

/**
 * Master data modules. One definition drives the list page, filters, forms and row actions for each module.
 *
 * Role lists mirror the backend rules: `read` for viewing, `write` for create and edit, `toggle` for activate and
 * deactivate, and `remove` for deletion. The backend checks every call, so these lists only decide what is shown.
 *
 * Field options:
 *   lockOnEdit  shown disabled when editing, and still sent (the backend requires it)
 *   inCreate / inEdit  set false to leave a field out of that form (for example, a flag changed by toggling)
 *   derive      computes the payload value from the other fields (for example, the state name from the code)
 *   optionsFrom loads options from a named source in services/optionSources.js
 *   numeric     sends a select value as a number
 */

const { SALESMAN, ADMIN, PRODUCTION, AUDITOR, OWNER } = ROLES;
const EVERYONE = [SALESMAN, ADMIN, PRODUCTION, AUDITOR, OWNER];

const ALL_FILTER = { value: '', label: 'All' };
const STATUS_FILTER = {
  key: 'active',
  label: 'Status',
  options: [ALL_FILTER, { value: 'true', label: 'Active' }, { value: 'false', label: 'Inactive' }],
};
const CUSTOMER_TYPES = [{ value: 'RETAILER', label: 'Retailer' }, { value: 'DISTRIBUTOR', label: 'Distributor' }];
const UNIT_TYPES = [{ value: 'MASS', label: 'Mass' }, { value: 'VOLUME', label: 'Volume' }, { value: 'COUNT', label: 'Count' }];
const VALUATION_METHODS = [
  { value: 'FIFO', label: 'FIFO (first in, first out)' },
  { value: 'WEIGHTED_AVERAGE', label: 'Weighted average' },
  { value: 'STANDARD_COST', label: 'Standard cost' },
];
// GST rates in use. Must match GstRules.ALLOWED_RATES on the backend.
const GST_RATES = ['0', '0.1', '0.25', '1.5', '3', '5', '12', '18', '28'].map((rate) => ({ value: rate, label: `${rate}%` }));
const STATE_OPTIONS = INDIAN_STATES.map((s) => ({ value: s.code, label: `${s.name} (${s.code})` }));
const STATE_FILTER = { key: 'stateCode', label: 'State', options: [ALL_FILTER, ...STATE_OPTIONS] };
const CUSTOMER_TYPE_FILTER = { key: 'customerType', label: 'Customer type', options: [ALL_FILTER, ...CUSTOMER_TYPES] };
const STATE_DERIVED = { name: 'state', type: 'derived', derive: (values) => stateNameForCode(values.stateCode) };

const MATERIAL_FIELDS = [
  { name: 'sku', label: 'SKU', required: true, maxLength: 30, uppercase: true, help: 'Letters, digits and hyphens. Used on bills of materials and stock documents.' },
  { name: 'name', label: 'Material name', required: true, maxLength: 150 },
  { name: 'unitId', label: 'Unit', type: 'select', required: true, optionsFrom: 'units' },
  { name: 'reorderLevel', label: 'Reorder level', type: 'number', required: true, min: 0, step: '0.001' },
  { name: 'valuationMethod', label: 'Valuation method', type: 'select', required: true, options: VALUATION_METHODS },
  { name: 'standardCost', label: 'Standard cost (₹ per unit)', type: 'number', required: true, min: 0, step: '0.0001' },
  { name: 'hsnCode', label: 'HSN code (optional)', maxLength: 8, help: '4 to 8 digits.' },
  { name: 'gstRate', label: 'GST rate', type: 'select', required: true, options: GST_RATES },
  { name: 'active', label: 'Active', type: 'checkbox' },
];

const MATERIAL_COLUMNS = [
  { key: 'sku', label: 'SKU' },
  { key: 'name', label: 'Name' },
  { key: 'unitCode', label: 'Unit' },
  { key: 'reorderLevel', label: 'Reorder level', type: 'quantity' },
  { key: 'valuationMethod', label: 'Valuation' },
  { key: 'standardCost', label: 'Standard cost', type: 'money' },
  { key: 'active', label: 'Status', type: 'active' },
];

const MATERIAL_FILTERS = [
  STATUS_FILTER,
  {
    key: 'valuationMethod',
    label: 'Valuation',
    options: [ALL_FILTER, ...VALUATION_METHODS],
  },
];

export const MASTER_MODULES = [
  {
    key: 'customers',
    path: '/masters/customers',
    title: 'Customers',
    noun: 'customer',
    endpoint: '/customers',
    description: 'Retailers and distributors, with GST registration, billing address, state and credit limit.',
    roles: { read: [SALESMAN, ADMIN, AUDITOR, OWNER], write: [ADMIN, SALESMAN], toggle: [ADMIN], remove: [ADMIN] },
    columns: [
      { key: 'code', label: 'Code' },
      { key: 'name', label: 'Name' },
      { key: 'customerType', label: 'Type' },
      { key: 'gstin', label: 'GSTIN' },
      { key: 'state', label: 'State' },
      { key: 'creditLimit', label: 'Credit limit', type: 'money' },
      { key: 'active', label: 'Status', type: 'active' },
    ],
    filters: [CUSTOMER_TYPE_FILTER, STATE_FILTER, STATUS_FILTER],
    fields: [
      { name: 'code', label: 'Customer code', required: true, maxLength: 20, uppercase: true, lockOnEdit: true },
      { name: 'name', label: 'Customer name', required: true, maxLength: 150 },
      { name: 'customerType', label: 'Customer type', type: 'select', required: true, options: CUSTOMER_TYPES },
      { name: 'gstin', label: 'GSTIN (optional)', maxLength: 15, uppercase: true, help: 'Leave blank for an unregistered customer. The first two digits must match the state.' },
      { name: 'billingAddress', label: 'Billing address', type: 'textarea', required: true, maxLength: 255 },
      { name: 'stateCode', label: 'State', type: 'select', required: true, options: STATE_OPTIONS },
      STATE_DERIVED,
      { name: 'city', label: 'City', maxLength: 100 },
      { name: 'phone', label: 'Phone', type: 'tel', maxLength: 20, help: 'Phone or email is required for suppliers. Customers may leave both blank.' },
      { name: 'email', label: 'Email', type: 'email', maxLength: 255 },
      { name: 'creditLimit', label: 'Credit limit (₹)', type: 'number', required: true, min: 0, step: '0.01' },
      { name: 'active', label: 'Active', type: 'checkbox' },
    ],
  },
  {
    key: 'suppliers',
    path: '/masters/suppliers',
    title: 'Suppliers',
    noun: 'supplier',
    endpoint: '/suppliers',
    description: 'Oil mills, flour mills, packaging and dairy suppliers, with their GST details and contacts.',
    roles: { read: [ADMIN, PRODUCTION, AUDITOR, OWNER], write: [ADMIN], toggle: [ADMIN], remove: [ADMIN] },
    columns: [
      { key: 'code', label: 'Code' },
      { key: 'name', label: 'Name' },
      { key: 'gstin', label: 'GSTIN' },
      { key: 'state', label: 'State' },
      { key: 'contactPerson', label: 'Contact' },
      { key: 'phone', label: 'Phone' },
      { key: 'active', label: 'Status', type: 'active' },
    ],
    filters: [STATE_FILTER, STATUS_FILTER],
    fields: [
      { name: 'code', label: 'Supplier code', required: true, maxLength: 20, uppercase: true, lockOnEdit: true },
      { name: 'name', label: 'Supplier name', required: true, maxLength: 150 },
      { name: 'gstin', label: 'GSTIN (optional)', maxLength: 15, uppercase: true, help: 'The first two digits must match the state.' },
      { name: 'address', label: 'Address', type: 'textarea', required: true, maxLength: 255 },
      { name: 'stateCode', label: 'State', type: 'select', required: true, options: STATE_OPTIONS },
      STATE_DERIVED,
      { name: 'city', label: 'City', maxLength: 100 },
      { name: 'contactPerson', label: 'Contact person', maxLength: 120 },
      { name: 'phone', label: 'Phone', type: 'tel', maxLength: 20, help: 'Enter a phone number or an email address.' },
      { name: 'email', label: 'Email', type: 'email', maxLength: 255 },
      { name: 'active', label: 'Active', type: 'checkbox' },
    ],
  },
  {
    key: 'products',
    path: '/masters/products',
    title: 'Products',
    noun: 'product',
    endpoint: '/products',
    description: 'Finished goods sold to customers. The pack size is the net weight of one packet in grams.',
    roles: { read: EVERYONE, write: [ADMIN], toggle: [ADMIN], remove: [ADMIN] },
    columns: [
      { key: 'sku', label: 'SKU' },
      { key: 'name', label: 'Name' },
      { key: 'categoryName', label: 'Category' },
      { key: 'packSize', label: 'Pack (g)', type: 'quantity' },
      { key: 'hsnCode', label: 'HSN' },
      { key: 'gstRate', label: 'GST', type: 'percent' },
      { key: 'sellingPrice', label: 'Price', type: 'money' },
      { key: 'active', label: 'Status', type: 'active' },
    ],
    filters: [{ key: 'categoryId', label: 'Category', optionsFrom: 'categories' }, STATUS_FILTER],
    fields: [
      { name: 'sku', label: 'SKU', required: true, maxLength: 30, uppercase: true, help: 'Letters, digits and hyphens.' },
      { name: 'name', label: 'Product name', required: true, maxLength: 150 },
      { name: 'categoryId', label: 'Category', type: 'select', required: true, optionsFrom: 'categories', numeric: true },
      { name: 'unitId', label: 'Stock unit', type: 'select', required: true, optionsFrom: 'units', numeric: true, help: 'Usually PKT (packet).' },
      { name: 'packSize', label: 'Pack size (grams)', type: 'number', required: true, min: 0.001, step: '0.001' },
      { name: 'hsnCode', label: 'HSN code', required: true, maxLength: 8, help: '4 to 8 digits.' },
      { name: 'gstRate', label: 'GST rate', type: 'select', required: true, options: GST_RATES },
      { name: 'sellingPrice', label: 'Selling price (₹)', type: 'number', required: true, min: 0, step: '0.01' },
      { name: 'active', label: 'Active', type: 'checkbox' },
    ],
  },
  {
    key: 'categories',
    path: '/masters/categories',
    title: 'Product categories',
    noun: 'category',
    endpoint: '/reference/product-categories',
    description: 'Groups of products, such as murukku, mixture, chips and sweets.',
    roles: { read: EVERYONE, write: [ADMIN], toggle: [ADMIN], remove: [ADMIN] },
    columns: [
      { key: 'code', label: 'Code' },
      { key: 'name', label: 'Name' },
      { key: 'description', label: 'Description' },
      { key: 'active', label: 'Status', type: 'active' },
    ],
    filters: [STATUS_FILTER],
    fields: [
      { name: 'code', label: 'Category code', required: true, maxLength: 20, uppercase: true, lockOnEdit: true, help: 'Upper-case letters or digits. Fixed after creation.' },
      { name: 'name', label: 'Category name', required: true, maxLength: 100 },
      { name: 'description', label: 'Description', type: 'textarea', maxLength: 255 },
      { name: 'active', label: 'Active', type: 'checkbox', inCreate: false, inEdit: false },
    ],
  },
  {
    key: 'units',
    path: '/masters/units',
    title: 'Units of measure',
    noun: 'unit',
    endpoint: '/reference/units',
    description: 'Units used by products, materials and stock. A unit that is in use cannot be deleted.',
    roles: { read: EVERYONE, write: [ADMIN], toggle: [ADMIN], remove: [ADMIN] },
    columns: [
      { key: 'code', label: 'Code' },
      { key: 'name', label: 'Name' },
      { key: 'unitType', label: 'Type' },
      { key: 'active', label: 'Status', type: 'active' },
    ],
    filters: [{ key: 'unitType', label: 'Type', options: [ALL_FILTER, ...UNIT_TYPES] }, STATUS_FILTER],
    fields: [
      { name: 'code', label: 'Unit code', required: true, maxLength: 10, uppercase: true, lockOnEdit: true, help: 'For example KG, G, L, NOS, PKT. Fixed after creation.' },
      { name: 'name', label: 'Unit name', required: true, maxLength: 50 },
      { name: 'unitType', label: 'Unit type', type: 'select', required: true, options: UNIT_TYPES },
      { name: 'active', label: 'Active', type: 'checkbox', inCreate: false, inEdit: false },
    ],
  },
  {
    key: 'raw-materials',
    path: '/masters/raw-materials',
    title: 'Raw materials',
    noun: 'raw material',
    endpoint: '/raw-materials',
    description: 'Ingredients used in batches, with reorder levels and the valuation method for consumption costs.',
    roles: { read: [ADMIN, PRODUCTION, AUDITOR, OWNER], write: [ADMIN, PRODUCTION], toggle: [ADMIN, PRODUCTION], remove: [ADMIN] },
    columns: MATERIAL_COLUMNS,
    filters: MATERIAL_FILTERS,
    fields: MATERIAL_FIELDS,
  },
  {
    key: 'packaging-materials',
    path: '/masters/packaging-materials',
    title: 'Packaging materials',
    noun: 'packaging material',
    endpoint: '/packaging-materials',
    description: 'Pouches, cartons and labels used to pack products.',
    roles: { read: [ADMIN, PRODUCTION, AUDITOR, OWNER], write: [ADMIN, PRODUCTION], toggle: [ADMIN, PRODUCTION], remove: [ADMIN] },
    columns: MATERIAL_COLUMNS,
    filters: MATERIAL_FILTERS,
    fields: MATERIAL_FIELDS,
  },
  {
    key: 'price-lists',
    path: '/masters/price-lists',
    title: 'Price lists',
    noun: 'price list',
    endpoint: '/price-lists',
    description: 'Dated selling prices per customer type. Sales orders use the list valid on the order date, then the product price.',
    roles: { read: [SALESMAN, ADMIN, AUDITOR, OWNER], write: [ADMIN], toggle: [ADMIN], remove: [ADMIN] },
    columns: [
      { key: 'code', label: 'Code' },
      { key: 'name', label: 'Name' },
      { key: 'customerType', label: 'Applies to' },
      { key: 'effectiveFrom', label: 'From', type: 'date' },
      { key: 'effectiveTo', label: 'To', type: 'date' },
      { key: 'items', label: 'Prices', type: 'count' },
      { key: 'active', label: 'Status', type: 'active' },
    ],
    filters: [{ key: 'customerType', label: 'Applies to', options: [ALL_FILTER, ...CUSTOMER_TYPES] }, STATUS_FILTER],
    fields: [
      { name: 'code', label: 'Price list code', required: true, maxLength: 30, uppercase: true, lockOnEdit: true },
      { name: 'name', label: 'Name', required: true, maxLength: 120 },
      {
        name: 'customerType',
        label: 'Applies to',
        type: 'select',
        options: [{ value: '', label: 'All customers' }, ...CUSTOMER_TYPES],
        help: 'Two active lists of the same type cannot overlap in dates.',
      },
      { name: 'effectiveFrom', label: 'Valid from', type: 'date', required: true },
      { name: 'effectiveTo', label: 'Valid to (optional)', type: 'date' },
      { name: 'notes', label: 'Notes', type: 'textarea', maxLength: 500 },
      { name: 'active', label: 'Active', type: 'checkbox' },
      {
        name: 'items',
        label: 'Prices',
        type: 'lines',
        required: true,
        min: 1,
        columns: [
          { name: 'productId', label: 'Product', type: 'select', required: true, optionsFrom: 'products', numeric: true },
          { name: 'unitPrice', label: 'Unit price (₹)', type: 'number', required: true, min: 0, step: '0.01' },
        ],
      },
    ],
  },
  {
    key: 'boms',
    path: '/masters/boms',
    title: 'Bills of materials',
    noun: 'BOM version',
    endpoint: '/boms',
    description: 'Recipes per batch. Only a draft can be edited. Activating a version retires the previous one.',
    lifecycle: 'bom',
    roles: { read: [ADMIN, PRODUCTION, AUDITOR, OWNER], write: [ADMIN, PRODUCTION], toggle: [ADMIN, PRODUCTION], remove: [ADMIN, PRODUCTION] },
    columns: [
      { key: 'productSku', label: 'Product SKU' },
      { key: 'productName', label: 'Product' },
      { key: 'version', label: 'Version' },
      { key: 'status', label: 'Status', type: 'status' },
      { key: 'batchOutputQuantity', label: 'Batch output', type: 'quantity' },
      { key: 'effectiveFrom', label: 'Effective from', type: 'date' },
      { key: 'items', label: 'Lines', type: 'count' },
    ],
    filters: [
      { key: 'status', label: 'Status', options: [ALL_FILTER, { value: 'DRAFT', label: 'Draft' }, { value: 'ACTIVE', label: 'Active' }, { value: 'INACTIVE', label: 'Inactive' }] },
      { key: 'productId', label: 'Product', optionsFrom: 'products' },
    ],
    fields: [
      { name: 'productId', label: 'Product', type: 'select', required: true, optionsFrom: 'products', numeric: true, lockOnEdit: true },
      { name: 'batchOutputQuantity', label: 'Batch output (packets)', type: 'number', required: true, min: 0.001, step: '0.001' },
      { name: 'effectiveFrom', label: 'Effective from', type: 'date' },
      { name: 'notes', label: 'Notes', type: 'textarea', maxLength: 500 },
      {
        name: 'items',
        label: 'Materials per batch',
        type: 'lines',
        required: true,
        min: 1,
        columns: [
          { name: 'material', label: 'Material', type: 'select', required: true, optionsFrom: 'materials' },
          { name: 'quantity', label: 'Quantity', type: 'number', required: true, min: 0.001, step: '0.001' },
          { name: 'wastagePercent', label: 'Wastage %', type: 'number', min: 0, max: 100, step: '0.01' },
        ],
        // The form uses "TYPE:id" for a material. The API takes itemType and itemId.
        mapLine: (line) => {
          const [itemType, itemId] = String(line.material).split(':');
          return {
            itemType,
            itemId: Number(itemId),
            quantity: Number(line.quantity),
            wastagePercent: line.wastagePercent === '' || line.wastagePercent == null ? 0 : Number(line.wastagePercent),
          };
        },
        load: (record) => (record.items ?? []).map((item) => ({
          material: `${item.itemType}:${item.itemId}`,
          quantity: item.quantity,
          wastagePercent: item.wastagePercent,
        })),
      },
    ],
  },
];

export const masterModuleByKey = Object.fromEntries(MASTER_MODULES.map((m) => [m.key, m]));
