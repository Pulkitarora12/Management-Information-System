/*
 * Source picker for MASTER_REF ("list") fields on the Designer and Edit Form screens.
 *
 * A field can take its list from:
 *   1. an existing (generic) master + one of its columns,
 *   2. a master uploaded here + one of its columns  (parsed on the server and held in the
 *      session; it is only SAVED when the form itself is saved),
 *   3. options typed in one by one.
 * A master with a single column has that column picked automatically.
 *
 * Each field row must contain: select[name=field_type], input[name=field_config],
 * input[name=field_upload]. The picker fills the two hidden inputs.
 */
window.MasterRefPicker = (function () {
    var settings = {
        canUpload: false,
        previewUrl: '/custom-forms/master-preview',
        mastersUrl: '/custom-forms/masters-info',
        valuesUrl: '/custom-forms/master-values',
        onChange: null          // called whenever a field's list changes (the Designer redraws its preview)
    };
    var valueCache = {};
    var mastersPromise = null;
    var counter = 0;

    var css = '' +
        '.mr-panel{grid-column:1/-1;display:none;background:#f7fafc;border:1px solid #e2e8f0;border-radius:8px;padding:12px 14px;margin-top:6px;font-size:13px;color:#4a5568}' +
        '.mr-rule{background:#fffaf0;border:1px solid #fbd38d;color:#744210;border-radius:6px;padding:8px 10px;margin-bottom:10px;font-size:12px;line-height:1.5}' +
        '.mr-modes label{display:inline-flex !important;align-items:center;gap:6px;margin:0 16px 0 0 !important;font-weight:500 !important;font-size:13px !important}' +
        '.mr-box{margin-top:10px}.mr-box[hidden]{display:none}' +
        '.mr-box select,.mr-box input[type=text]{width:100%;margin-top:4px}' +
        '.mr-panel{min-width:0}' +
        '.mr-drop{display:flex !important;flex-direction:column;align-items:center;justify-content:center;gap:4px;margin:8px 0 0 !important;padding:18px 12px;border:2px dashed #cbd5e0;border-radius:10px;background:#fff;cursor:pointer;text-align:center;transition:border-color .15s,background .15s}' +
        '.mr-drop:hover,.mr-drop.mr-over{border-color:#667eea;background:#eef2ff}' +
        '.mr-drop svg{color:#667eea}' +
        '.mr-drop-title{font-size:14px;font-weight:700;color:#2d3748;word-break:break-all}' +
        '.mr-drop-sub{font-size:12px;font-weight:500;color:#718096}' +
        '.mr-status,.mr-error,.mr-ok{white-space:normal;overflow-wrap:anywhere}' +
        '.mr-row{display:flex;gap:8px;align-items:center;margin-top:6px}' +
        '.mr-row input{flex:1}' +
        '.mr-btn{background:#edf2f7;color:#4a5568;border:none;border-radius:8px;padding:8px 12px;font-weight:600;font-size:12px;cursor:pointer}' +
        '.mr-x{background:#fff5f5;color:#e53e3e;border:1px solid #fed7d7;border-radius:8px;padding:6px 10px;cursor:pointer;font-weight:700}' +
        '.mr-opt-editor{grid-column:1/-1;background:#f7fafc;border:1px solid #e2e8f0;border-radius:8px;padding:12px 14px;margin-top:6px;font-size:13px;color:#4a5568;min-width:0}' +
        '.mr-note{font-size:12px;color:#718096;margin-top:4px}' +
        '.mr-error{font-size:12px;color:#c53030;margin-top:6px;font-weight:600}' +
        '.mr-ok{font-size:12px;color:#276749;margin-top:6px;font-weight:600}';

    function injectCss() {
        if (document.getElementById('mr-css')) return;
        var tag = document.createElement('style');
        tag.id = 'mr-css';
        tag.textContent = css;
        document.head.appendChild(tag);
    }

    function loadMasters() {
        if (!mastersPromise) {
            mastersPromise = fetch(settings.mastersUrl, {credentials: 'same-origin'})
                .then(function (r) { return r.ok ? r.json() : []; })
                .catch(function () { return []; });
        }
        return mastersPromise;
    }

    function make(html) {
        var d = document.createElement('div');
        d.innerHTML = html.trim();
        return d.firstChild;
    }

    function fillColumns(select, columns, noteEl) {
        select.innerHTML = '';
        if (columns.length !== 1) {
            select.appendChild(new Option('-- choose a column --', ''));
        }
        columns.forEach(function (c) { select.appendChild(new Option(c, c)); });
        if (columns.length === 1) {
            select.value = columns[0];
            noteEl.textContent = 'This master has only one column, so it was picked automatically.';
        } else {
            noteEl.textContent = '';
        }
    }

    function build(row) {
        var n = ++counter;
        var panel = make(
            '<div class="mr-panel">' +
            '<div class="mr-rule">Need the same master in more than one field? Create it once under ' +
            '<strong>Masters</strong> (generic masters) first, then pick it here for each field.</div>' +
            '<div class="mr-modes">' +
            '<label><input type="radio" name="mrmode' + n + '" value="MASTER"> Pick a master</label>' +
            (settings.canUpload ? '<label><input type="radio" name="mrmode' + n + '" value="UPLOAD"> Upload a master</label>' : '') +
            '<label><input type="radio" name="mrmode' + n + '" value="OPTIONS"> Type options</label>' +
            '</div>' +
            '<div class="mr-box mr-master" hidden>' +
            '<div>Master</div><select class="mr-master-select"><option value="">Loading...</option></select>' +
            '<div style="margin-top:8px">Column</div><select class="mr-master-col"></select>' +
            '<div class="mr-note mr-master-note"></div></div>' +
            '<div class="mr-box mr-upload" hidden>' +
            '<div>Excel (.xlsx) or CSV file: master name in row 1, column names in row 2, data from row 3.</div>' +
            '<label class="mr-drop">' +
            '<input type="file" class="mr-file" accept=".xlsx,.csv" hidden>' +
            '<svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="17 8 12 3 7 8"/><line x1="12" y1="3" x2="12" y2="15"/></svg>' +
            '<span class="mr-drop-title">Choose a file</span>' +
            '<span class="mr-drop-sub">.xlsx or .csv &middot; click here or drag the file in</span>' +
            '</label>' +
            '<div class="mr-status"></div>' +
            '<div class="mr-upload-cols" hidden><div style="margin-top:8px">Column</div><select class="mr-upload-col"></select>' +
            '<div class="mr-note mr-upload-note"></div></div>' +
            '<div class="mr-note">Not saved until you save the form.</div></div>' +
            '<div class="mr-box mr-options" hidden>' +
            '<div>Options</div><div class="mr-optlist"></div>' +
            '<button type="button" class="mr-btn mr-addopt" style="margin-top:8px">+ Add option</button></div>' +
            '<div class="mr-error mr-panel-error"></div>' +
            '</div>');
        panel._staged = null;
        row.appendChild(panel);
        return panel;
    }

    function addOption(panel, value) {
        var list = panel.querySelector('.mr-optlist');
        var r = make('<div class="mr-row"><input type="text" class="mr-opt" placeholder="Option"><button type="button" class="mr-x" title="Remove">&times;</button></div>');
        r.querySelector('input').value = value || '';
        r.querySelector('input').addEventListener('input', function () { update(panel.closest('.field-row')); });
        r.querySelector('button').addEventListener('click', function () {
            if (list.children.length > 1) {
                r.remove();
                update(panel.closest('.field-row'));
            }
        });
        list.appendChild(r);
    }

    function mode(panel) {
        var checked = panel.querySelector('input[type=radio]:checked');
        return checked ? checked.value : '';
    }

    function setConfig(row, config, token) {
        row.querySelector('[name=field_config]').value = config ? JSON.stringify(config) : '';
        row.querySelector('[name=field_upload]').value = token || '';
    }

    /** Recomputes the hidden config / upload token from what is currently chosen in the panel. */
    function update(row) {
        var panel = row.querySelector('.mr-panel');
        if (!panel) return;
        var m = mode(panel);
        panel.querySelector('.mr-panel-error').textContent = '';
        if (m === 'MASTER') {
            var master = panel.querySelector('.mr-master-select').value;
            var col = panel.querySelector('.mr-master-col').value;
            setConfig(row, master && col ? {source: 'MASTER', masterName: master, columnName: col} : null, '');
        } else if (m === 'UPLOAD') {
            var staged = panel._staged;
            var ucol = panel.querySelector('.mr-upload-col').value;
            setConfig(row, staged && ucol ? {source: 'MASTER', masterName: staged.name, columnName: ucol} : null,
                staged && ucol ? staged.token : '');
        } else if (m === 'OPTIONS') {
            var options = [];
            panel.querySelectorAll('.mr-opt').forEach(function (i) {
                var v = i.value.trim();
                if (v && options.indexOf(v) < 0) options.push(v);
            });
            setConfig(row, options.length ? {source: 'OPTIONS', options: options} : null, '');
        } else {
            setConfig(row, null, '');
        }
        refreshValues(row, m, panel);
    }

    /** Keeps row._values = the values the field's dropdown would offer, so the preview can show them. */
    function refreshValues(row, m, panel) {
        function done(values) {
            row._values = values;
            if (settings.onChange) settings.onChange();
        }
        if (m === 'OPTIONS') {
            var options = [];
            panel.querySelectorAll('.mr-opt').forEach(function (i) {
                var v = i.value.trim();
                if (v && options.indexOf(v) < 0) options.push(v);
            });
            return done(options);
        }
        if (m === 'UPLOAD') {
            var col = panel.querySelector('.mr-upload-col').value;
            var staged = panel._staged;
            return done(staged && col && staged.values ? (staged.values[col] || []) : []);
        }
        if (m === 'MASTER') {
            var master = panel.querySelector('.mr-master-select').value;
            var column = panel.querySelector('.mr-master-col').value;
            if (!master || !column) return done([]);
            var key = master + '\u0000' + column;
            if (valueCache[key]) return done(valueCache[key]);
            row._values = [];
            fetch(settings.valuesUrl + '?name=' + encodeURIComponent(master) + '&column=' + encodeURIComponent(column),
                {credentials: 'same-origin'})
                .then(function (r) { return r.ok ? r.json() : []; })
                .catch(function () { return []; })
                .then(function (values) { valueCache[key] = values; done(values); });
            return;
        }
        done([]);
    }

    function showMode(row) {
        var panel = row.querySelector('.mr-panel');
        var m = mode(panel);
        panel.querySelector('.mr-master').hidden = m !== 'MASTER';
        panel.querySelector('.mr-upload').hidden = m !== 'UPLOAD';
        panel.querySelector('.mr-options').hidden = m !== 'OPTIONS';
        if (m === 'OPTIONS' && panel.querySelectorAll('.mr-opt').length === 0) addOption(panel, '');
        update(row);
    }

    function wirePanel(row) {
        var panel = row.querySelector('.mr-panel');

        panel.querySelectorAll('input[type=radio]').forEach(function (r) {
            r.addEventListener('change', function () { showMode(row); });
        });

        var masterSelect = panel.querySelector('.mr-master-select');
        var masterCol = panel.querySelector('.mr-master-col');
        loadMasters().then(function (masters) {
            masterSelect.innerHTML = '';
            masterSelect.appendChild(new Option(masters.length ? '-- choose a master --' : 'No masters yet', ''));
            masters.forEach(function (mm) { masterSelect.appendChild(new Option(mm.name, mm.name)); });
            masterSelect._masters = masters;
        });
        masterSelect.addEventListener('change', function () {
            var found = (masterSelect._masters || []).filter(function (mm) { return mm.name === masterSelect.value; })[0];
            fillColumns(masterCol, found ? found.columns : [], panel.querySelector('.mr-master-note'));
            update(row);
        });
        masterCol.addEventListener('change', function () { update(row); });

        var file = panel.querySelector('.mr-file');
        var status = panel.querySelector('.mr-status');
        var uploadCols = panel.querySelector('.mr-upload-cols');
        var uploadCol = panel.querySelector('.mr-upload-col');
        var drop = panel.querySelector('.mr-drop');
        var dropTitle = panel.querySelector('.mr-drop-title');
        ['dragenter', 'dragover'].forEach(function (ev) {
            drop.addEventListener(ev, function (e) { e.preventDefault(); drop.classList.add('mr-over'); });
        });
        ['dragleave', 'drop'].forEach(function (ev) {
            drop.addEventListener(ev, function () { drop.classList.remove('mr-over'); });
        });
        drop.addEventListener('drop', function (e) {
            e.preventDefault();
            if (e.dataTransfer && e.dataTransfer.files.length) {
                file.files = e.dataTransfer.files;
                file.dispatchEvent(new Event('change'));
            }
        });
        file.addEventListener('change', function () {
            panel._staged = null;
            uploadCols.hidden = true;
            status.className = 'mr-status';
            status.textContent = '';
            dropTitle.textContent = file.files.length ? file.files[0].name : 'Choose a file';
            update(row);
            if (!file.files.length) return;
            var data = new FormData();
            data.append('file', file.files[0]);
            status.textContent = 'Reading file...';
            fetch(settings.previewUrl, {method: 'POST', body: data, credentials: 'same-origin'})
                .then(function (r) { return r.json().then(function (j) { return {ok: r.ok, body: j}; }); })
                .then(function (res) {
                    if (!res.ok) {
                        status.className = 'mr-error';
                        status.textContent = res.body.error || 'Could not read that file.';
                        file.value = '';   // lets the same file be chosen again after the problem is fixed
                        return;
                    }
                    panel._staged = res.body;
                    status.className = 'mr-ok';
                    status.textContent = 'Master "' + res.body.name + '" read: ' + res.body.rowCount + ' rows, ' +
                        res.body.columns.length + ' column(s).';
                    fillColumns(uploadCol, res.body.columns, panel.querySelector('.mr-upload-note'));
                    uploadCols.hidden = false;
                    update(row);
                })
                .catch(function () {
                    status.className = 'mr-error';
                    status.textContent = 'Upload failed. Check your connection and permissions.';
                });
        });
        uploadCol.addEventListener('change', function () { update(row); });

        panel.querySelector('.mr-addopt').addEventListener('click', function () {
            addOption(panel, '');
            update(row);
        });
    }

    function syncVisibility(row) {
        var panel = row.querySelector('.mr-panel');
        var isList = row.querySelector('[name=field_type]').value === 'MASTER_REF';
        panel.style.display = isList ? 'block' : 'none';
        if (!isList) setConfig(row, null, '');
        else update(row);
    }

    return {
        init: function (options) {
            Object.keys(options || {}).forEach(function (k) { settings[k] = options[k]; });
            injectCss();
        },

        /** Call once for every field row (new rows only). */
        attach: function (row) {
            injectCss();
            if (row.querySelector('.mr-panel')) return;
            build(row);
            wirePanel(row);
            row.querySelector('[name=field_type]').addEventListener('change', function () { syncVisibility(row); });
            syncVisibility(row);
        },

        /**
         * Edit Form: lets the typed options of an existing list field be edited, removed or added to.
         * Each editor box (.mr-opt-editor, data-options = JSON array) writes the field's new list into
         * the hidden input[name=existing_config] of its row.
         */
        bindOptionEditors: function () {
            injectCss();
            document.querySelectorAll('.mr-opt-editor').forEach(function (box) {
                var row = box.closest('.field-row');
                var hidden = row.querySelector('[name=existing_config]');
                var initial = [];
                try { initial = JSON.parse(box.getAttribute('data-options') || '[]'); } catch (e) { initial = []; }
                box.innerHTML = '<div style="font-weight:600;color:#2d3748">Options</div>' +
                    '<div class="mr-optlist"></div>' +
                    '<button type="button" class="mr-btn mr-addopt" style="margin-top:8px">+ Add option</button>' +
                    '<div class="mr-note">Changes apply to new entries. Entries already saved keep the value they were saved with.</div>';
                var list = box.querySelector('.mr-optlist');

                function sync() {
                    var options = [];
                    list.querySelectorAll('.mr-opt').forEach(function (i) {
                        var v = i.value.trim();
                        if (v && options.indexOf(v) < 0) options.push(v);
                    });
                    hidden.value = JSON.stringify({source: 'OPTIONS', options: options});
                }

                function add(value) {
                    var r = document.createElement('div');
                    r.className = 'mr-row';
                    r.innerHTML = '<input type="text" class="mr-opt" placeholder="Option">' +
                        '<button type="button" class="mr-x" title="Remove">&times;</button>';
                    r.querySelector('input').value = value || '';
                    r.querySelector('input').addEventListener('input', sync);
                    r.querySelector('button').addEventListener('click', function () {
                        if (list.children.length > 1) { r.remove(); sync(); }
                    });
                    list.appendChild(r);
                }

                (initial.length ? initial : ['']).forEach(add);
                box.querySelector('.mr-addopt').addEventListener('click', function () { add(''); sync(); });
                sync();
            });
        },

        /**
         * Submits the form in the background. On a problem the page stays exactly as it is and the message
         * is shown at the top (errorEl); on success the browser goes to the address the server returns.
         * Register this AFTER guardForm so an incomplete list field is caught first.
         */
        bindBackgroundSubmit: function (form, errorEl) {
            var button = form.querySelector('button[type=submit]');
            function showError(message) {
                errorEl.textContent = message;
                errorEl.style.display = 'block';
                errorEl.scrollIntoView({behavior: 'smooth', block: 'start'});
            }
            form.addEventListener('submit', function (e) {
                if (e.defaultPrevented) return;
                e.preventDefault();
                errorEl.style.display = 'none';
                if (button) button.disabled = true;
                fetch(form.getAttribute('action'), {
                    method: 'POST',
                    body: new URLSearchParams(new FormData(form)),
                    credentials: 'same-origin'
                })
                    .then(function (r) {
                        var json = (r.headers.get('content-type') || '').indexOf('json') >= 0;
                        return (json ? r.json() : Promise.resolve(null)).then(function (body) {
                            return {ok: r.ok, status: r.status, body: body};
                        });
                    })
                    .then(function (res) {
                        if (res.ok && res.body && res.body.redirect) {
                            window.location.href = res.body.redirect;
                            return;
                        }
                        if (button) button.disabled = false;
                        if (res.body && res.body.error) showError(res.body.error);
                        else if (res.status === 403) showError('You do not have permission to do this.');
                        else showError('Could not save. Your session may have expired - reload the page and sign in again (copy anything you need first).');
                    })
                    .catch(function () {
                        if (button) button.disabled = false;
                        showError('Could not reach the server. Check your connection and try again.');
                    });
            });
        },

        /** Blocks submit while a list field has no complete source. */
        guardForm: function (form) {
            form.addEventListener('submit', function (e) {
                var firstBad = null;
                form.querySelectorAll('.field-row').forEach(function (row) {
                    var type = row.querySelector('[name=field_type]');
                    if (!type || type.value !== 'MASTER_REF') return;
                    update(row);
                    if (!row.querySelector('[name=field_config]').value) {
                        var panel = row.querySelector('.mr-panel');
                        var msg = 'Choose where this list comes from: pick a master and column, upload one, or type options.';
                        if (mode(panel) === 'UPLOAD' && !panel._staged) msg = 'Choose a file to upload, then pick its column.';
                        panel.querySelector('.mr-panel-error').textContent = msg;
                        if (!firstBad) firstBad = panel;
                    }
                });
                if (firstBad) {
                    e.preventDefault();
                    firstBad.scrollIntoView({behavior: 'smooth', block: 'center'});
                }
            });
        }
    };
})();
