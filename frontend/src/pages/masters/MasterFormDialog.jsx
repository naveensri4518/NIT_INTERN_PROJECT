import { useEffect, useId, useState } from 'react';
import apiClient from '../../services/apiClient';
import { toApiError } from '../../services/apiError';
import { OPTION_SOURCES } from '../../services/optionSources';
import Modal from '../../components/ui/Modal';

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

const inputClass = (invalid) => `w-full rounded-lg border px-3 py-2 text-sm focus:outline-none focus:ring-2 focus:ring-orange-500/30 disabled:bg-stone-100 disabled:text-stone-500 ${
  invalid ? 'border-rose-400 focus:border-rose-500' : 'border-stone-300 focus:border-orange-500'
}`;

function initialValues(fields, record) {
  const values = {};
  for (const field of fields) {
    if (field.type === 'derived') continue;
    if (field.type === 'lines') {
      values[field.name] = record
        ? (field.load ? field.load(record) : (record[field.name] ?? []).map((line) => pick(line, field.columns)))
        : [emptyLine(field.columns)];
    } else if (field.type === 'checkbox') {
      values[field.name] = record ? Boolean(record[field.name]) : true;
    } else {
      values[field.name] = record ? (record[field.name] ?? '') : '';
    }
  }
  return values;
}

function pick(line, columns) {
  const out = {};
  for (const column of columns) out[column.name] = line[column.name] == null ? '' : String(line[column.name]);
  return out;
}

function emptyLine(columns) {
  return Object.fromEntries(columns.map((column) => [column.name, '']));
}

function convert(value, asNumber) {
  if (value === '' || value == null) return null;
  return asNumber ? Number(value) : value;
}

/** Turns the form state into the request body. Blank optional text becomes null, and numbers become numbers. */
export function buildPayload(fields, values) {
  const payload = {};
  for (const field of fields) {
    if (field.type === 'derived') {
      payload[field.name] = field.derive(values);
    } else if (field.type === 'lines') {
      payload[field.name] = (values[field.name] ?? []).map((line) => (field.mapLine
        ? field.mapLine(line)
        : Object.fromEntries(field.columns.map((column) => [column.name, convert(line[column.name], column.type === 'number' || column.numeric)]))));
    } else if (field.type === 'checkbox') {
      payload[field.name] = Boolean(values[field.name]);
    } else if (field.type === 'number') {
      payload[field.name] = convert(values[field.name], true);
    } else {
      let text = typeof values[field.name] === 'string' ? values[field.name].trim() : values[field.name];
      if (field.uppercase && typeof text === 'string') text = text.toUpperCase();
      payload[field.name] = field.numeric ? convert(text, true) : convert(text, false);
    }
  }
  return payload;
}

function validate(fields, values) {
  const errors = {};
  for (const field of fields) {
    if (field.type === 'derived' || field.type === 'checkbox') continue;
    const value = values[field.name];

    if (field.type === 'lines') {
      const lines = value ?? [];
      if (lines.length < (field.min ?? 0)) {
        errors[field.name] = `Add at least ${field.min} line.`;
      } else {
        const bad = lines.findIndex((line) => field.columns.some((c) => c.required && String(line[c.name] ?? '').trim() === ''));
        if (bad >= 0) errors[field.name] = `Complete every field in line ${bad + 1}.`;
      }
      continue;
    }

    const text = typeof value === 'string' ? value.trim() : value;
    if (field.required && (text === '' || text == null)) {
      errors[field.name] = 'Required.';
    } else if (field.type === 'number' && text !== '' && text != null) {
      const number = Number(text);
      if (!Number.isFinite(number)) errors[field.name] = 'Enter a number.';
      else if (field.min != null && number < field.min) errors[field.name] = `Must be ${field.min} or more.`;
      else if (field.max != null && number > field.max) errors[field.name] = `Must be ${field.max} or less.`;
    } else if (field.type === 'email' && text && !EMAIL.test(text)) {
      errors[field.name] = 'Enter a valid email address.';
    } else if (field.maxLength && typeof text === 'string' && text.length > field.maxLength) {
      errors[field.name] = `At most ${field.maxLength} characters.`;
    }
  }
  return errors;
}

/** Maps server field errors onto form fields. Errors on fields that are not shown are listed in the banner. */
function mapServerErrors(fieldErrors, fields) {
  const names = new Set(fields.map((f) => f.name));
  const inForm = {};
  const other = [];
  for (const [key, message] of Object.entries(fieldErrors ?? {})) {
    const target = key === 'state' ? 'stateCode' : key;
    if (names.has(target)) inForm[target] = message;
    else other.push(`${key} ${message}`);
  }
  return { inForm, other };
}

/** Create or edit form for a master record. Client checks run first, and the server's field errors appear next to the field. */
export default function MasterFormDialog({ module, record, onClose, onSaved }) {
  const isEdit = Boolean(record);
  const fields = module.fields.filter((f) => (isEdit ? f.inEdit !== false : f.inCreate !== false));
  const formId = useId();

  const [values, setValues] = useState(() => initialValues(fields, record));
  const [errors, setErrors] = useState({});
  const [banner, setBanner] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [options, setOptions] = useState({});
  const [loadingOptions, setLoadingOptions] = useState(true);

  useEffect(() => {
    let active = true;
    const sources = new Set();
    for (const field of fields) {
      if (field.optionsFrom) sources.add(field.optionsFrom);
      for (const column of field.columns ?? []) if (column.optionsFrom) sources.add(column.optionsFrom);
    }
    Promise.all([...sources].map((name) => OPTION_SOURCES[name]().then((list) => [name, list])))
      .then((entries) => {
        if (active) setOptions(Object.fromEntries(entries));
      })
      .catch((error) => {
        if (active) setBanner(toApiError(error).message);
      })
      .finally(() => {
        if (active) setLoadingOptions(false);
      });
    return () => {
      active = false;
    };
    // The option sources depend only on the module, not on the record being edited.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [module]);

  const setValue = (name, value) => {
    setValues((current) => ({ ...current, [name]: value }));
    setErrors((current) => ({ ...current, [name]: undefined }));
  };

  const setLineValue = (name, index, column, value) => {
    setValues((current) => ({
      ...current,
      [name]: current[name].map((line, i) => (i === index ? { ...line, [column]: value } : line)),
    }));
    setErrors((current) => ({ ...current, [name]: undefined }));
  };

  const addLine = (field) => setValue(field.name, [...values[field.name], emptyLine(field.columns)]);
  const removeLine = (field, index) => setValue(field.name, values[field.name].filter((_, i) => i !== index));

  const handleSubmit = async (event) => {
    event.preventDefault();
    const clientErrors = validate(fields, values);
    setErrors(clientErrors);
    setBanner('');
    if (Object.keys(clientErrors).length > 0) return;

    setSubmitting(true);
    try {
      const payload = buildPayload(fields, values);
      if (isEdit) {
        await apiClient.put(`${module.endpoint}/${record.id}`, payload);
      } else {
        await apiClient.post(module.endpoint, payload);
      }
      onSaved(isEdit ? `${capitalise(module.noun)} updated.` : `${capitalise(module.noun)} created.`);
    } catch (error) {
      const apiError = toApiError(error);
      const { inForm, other } = mapServerErrors(apiError.fieldErrors, fields);
      setErrors(inForm);
      setBanner([Object.keys(inForm).length ? 'Please correct the highlighted fields.' : apiError.message, ...other].join(' '));
    } finally {
      setSubmitting(false);
    }
  };

  const optionsFor = (field) => field.options ?? options[field.optionsFrom] ?? [];

  const renderControl = (field) => {
    const value = values[field.name];
    const invalid = Boolean(errors[field.name]);
    const disabled = (isEdit && field.lockOnEdit) || submitting;
    const id = `${formId}-${field.name}`;
    const onChange = (event) => setValue(field.name, event.target.type === 'checkbox' ? event.target.checked : event.target.value);

    switch (field.type) {
      case 'checkbox':
        return (
          <label className="flex items-center gap-2 text-sm">
            <input id={id} type="checkbox" checked={Boolean(value)} disabled={submitting} onChange={onChange} className="h-4 w-4 rounded border-stone-300 text-orange-600" />
            <span>{field.label}</span>
          </label>
        );
      case 'textarea':
        return <textarea id={id} rows={3} value={value} disabled={disabled} onChange={onChange} className={inputClass(invalid)} />;
      case 'select':
        return (
          <select id={id} value={value ?? ''} disabled={disabled || (loadingOptions && field.optionsFrom)} onChange={onChange} className={inputClass(invalid)}>
            {!field.options && <option value="">{loadingOptions ? 'Loading…' : 'Select…'}</option>}
            {field.options && !field.options.some((o) => o.value === '') && <option value="">Select…</option>}
            {optionsFor(field).map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
          </select>
        );
      case 'number':
        return <input id={id} type="number" value={value} disabled={disabled} min={field.min} max={field.max} step={field.step ?? 'any'} onChange={onChange} className={inputClass(invalid)} />;
      case 'date':
        return <input id={id} type="date" value={value} disabled={disabled} onChange={onChange} className={inputClass(invalid)} />;
      case 'lines':
        return null;
      default:
        return <input id={id} type={field.type ?? 'text'} value={value} disabled={disabled} maxLength={field.maxLength} onChange={onChange} className={inputClass(invalid)} />;
    }
  };

  const renderLines = (field) => (
    <div className="space-y-3">
      {(values[field.name] ?? []).map((line, index) => (
        <div key={index} className="grid gap-2 rounded-lg border border-stone-200 p-3 sm:grid-cols-[1fr_1fr_auto] sm:items-end">
          {field.columns.map((column) => {
            const columnOptions = column.options ?? options[column.optionsFrom] ?? [];
            const id = `${formId}-${field.name}-${index}-${column.name}`;
            return (
              <div key={column.name}>
                <label htmlFor={id} className="mb-1 block text-xs font-medium text-stone-600">{column.label}</label>
                {column.type === 'select' ? (
                  <select id={id} value={line[column.name] ?? ''} disabled={submitting} onChange={(e) => setLineValue(field.name, index, column.name, e.target.value)} className={inputClass(false)}>
                    <option value="">Select…</option>
                    {columnOptions.map((option) => <option key={option.value} value={option.value}>{option.label}</option>)}
                  </select>
                ) : (
                  <input id={id} type="number" step={column.step ?? 'any'} min={column.min} max={column.max} value={line[column.name] ?? ''} disabled={submitting} onChange={(e) => setLineValue(field.name, index, column.name, e.target.value)} className={inputClass(false)} />
                )}
              </div>
            );
          })}
          <button type="button" onClick={() => removeLine(field, index)} disabled={submitting || (values[field.name].length <= 1)} className="rounded-md border border-stone-300 px-3 py-2 text-sm text-stone-600 hover:bg-stone-50 disabled:opacity-40">
            Remove
          </button>
        </div>
      ))}
      <button type="button" onClick={() => addLine(field)} disabled={submitting} className="text-sm font-medium text-orange-700 hover:underline disabled:opacity-50">
        + Add line
      </button>
    </div>
  );

  return (
    <Modal
      open
      size={fields.some((f) => f.type === 'lines') ? 'lg' : 'md'}
      title={`${isEdit ? 'Edit' : 'New'} ${module.noun}`}
      description={isEdit ? 'Changes are saved immediately and recorded in the audit log.' : module.description}
      onClose={onClose}
      dismissible={!submitting}
      footer={(
        <>
          <button type="button" onClick={onClose} disabled={submitting} className="rounded-lg border border-stone-300 px-4 py-2 text-sm font-medium hover:bg-stone-50 disabled:opacity-50">
            Cancel
          </button>
          <button type="submit" form={formId} disabled={submitting} className="rounded-lg bg-orange-600 px-4 py-2 text-sm font-semibold text-white hover:bg-orange-700 disabled:opacity-60">
            {submitting ? 'Saving…' : isEdit ? 'Save changes' : `Create ${module.noun}`}
          </button>
        </>
      )}
    >
      {banner && <p role="alert" className="mb-4 rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-800">{banner}</p>}
      <form id={formId} onSubmit={handleSubmit} noValidate className="grid gap-4 sm:grid-cols-2">
        {fields.filter((f) => f.type !== 'derived').map((field) => {
          const wide = field.type === 'lines' || field.type === 'textarea' || field.type === 'checkbox';
          const id = `${formId}-${field.name}`;
          return (
            <div key={field.name} className={wide ? 'sm:col-span-2' : ''}>
              {field.type !== 'checkbox' && (
                <label htmlFor={field.type === 'lines' ? undefined : id} className="mb-1 block text-sm font-medium text-stone-700">
                  {field.label}{field.required && <span className="text-rose-600"> *</span>}
                </label>
              )}
              {field.type === 'lines' ? renderLines(field) : renderControl(field)}
              {field.help && !errors[field.name] && <p className="mt-1 text-xs text-stone-500">{field.help}</p>}
              {errors[field.name] && <p className="mt-1 text-xs text-rose-700">{errors[field.name]}</p>}
            </div>
          );
        })}
      </form>
    </Modal>
  );
}

function capitalise(text) {
  return text.charAt(0).toUpperCase() + text.slice(1);
}
