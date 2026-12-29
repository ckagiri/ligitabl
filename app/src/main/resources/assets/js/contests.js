function abbreviateSprintName(name) {
  return name.replace(/^Sprint\s*/i, 'S');
}

function sprintLine(sprint, abbreviate) {
  const name = abbreviate ? abbreviateSprintName(sprint.name) : sprint.name;
  const dates = name + '  •  ' + sprint.startDate + ' – ' + sprint.endDate;
  // Drop the GW range on mobile (abbreviate=true) so the line fits the narrower width.
  return abbreviate ? dates : dates + '  •  ' + sprint.gwLabel;
}

function renderStructureHierarchy(sprints, quarters, from, to, abbreviate) {
  if (!from || !to) return '';
  const inRange = sprints.filter(s => s.num >= from.num && s.num <= to.num);

  if (from.num === to.num) {
    return sprintLine(from, abbreviate);
  }

  // Quarters wholly in range group their sprints; a sprint outside them stands on its own.
  const isWhole = code => sprints.every(s => s.quarterCode !== code || inRange.includes(s));
  const groups = [];
  inRange.forEach(sprint => {
    const code = isWhole(sprint.quarterCode) ? sprint.quarterCode : null;
    const last = groups[groups.length - 1];
    if (code && last && last.quarterCode === code) last.sprints.push(sprint);
    else groups.push({ quarterCode: code, sprints: [sprint] });
  });
  const quarterName = code => (quarters.find(q => q.code === code) || {}).name || code;
  const branch = (items, pad) => items.map((item, i) => pad + (i < items.length - 1 ? '├── ' : '└── ') + item);
  const sprintLines = group => group.sprints.map(s => sprintLine(s, abbreviate));

  if (groups.length === 1) {
    return [quarterName(groups[0].quarterCode), ...branch(sprintLines(groups[0]), '')].join('\n');
  }

  const lines = ['Overall'];
  groups.forEach((group, i) => {
    const isLast = i === groups.length - 1;
    const connector = isLast ? '└── ' : '├── ';
    if (!group.quarterCode) {
      lines.push(connector + sprintLine(group.sprints[0], abbreviate));
      return;
    }
    lines.push(connector + quarterName(group.quarterCode));
    lines.push(...branch(sprintLines(group), isLast ? '    ' : '│   '));
  });
  return lines.join('\n');
}

function statusIcon(status) {
  if (status === 'LIVE')     return '🟢';
  if (status === 'FINISHED') return '🏁';
  if (status === 'NEXT')     return '🎯';
  return '⏳';
}

window.contestCreator = function () {
  const d = window.__contestCreateData || {};
  return {
    fromOpen: false,
    toOpen: false,
    fromDropUp: false,
    toDropUp: false,
    windowHelpOpen: false,
    structureOpen: true,
    selectedFrom: null,
    selectedTo: null,
    sprints: d.sprints || [],
    quarters: d.quarters || [],

    init() {
      if (d.fromSprintCode) this.selectedFrom = this.sprints.find(s => s.code === d.fromSprintCode) || null;
      if (d.toSprintCode)   this.selectedTo   = this.sprints.find(s => s.code === d.toSprintCode)   || null;
    },

    // The desktop dropdown is capped at max-h-80; flip it above the trigger when it won't fit
    // below but will above, so it doesn't overlap the submit buttons and footer.
    shouldDropUp(triggerEl) {
      const rect = triggerEl.getBoundingClientRect();
      const dropdownHeight = 320;
      const spaceBelow = window.innerHeight - rect.bottom;
      const spaceAbove = rect.top;
      return spaceBelow < dropdownHeight && spaceAbove > spaceBelow;
    },

    toggleFrom(triggerEl) {
      this.toOpen = false;
      if (this.fromOpen) { this.fromOpen = false; return; }
      this.fromDropUp = this.shouldDropUp(triggerEl);
      this.fromOpen = true;
    },

    toggleTo(triggerEl) {
      if (!this.selectedFrom) return;
      this.fromOpen = false;
      if (this.toOpen) { this.toOpen = false; return; }
      this.toDropUp = this.shouldDropUp(triggerEl);
      this.toOpen = true;
    },

    isUnavailable(s) { return s.status === 'PAST' || s.status === 'LOCKED'; },

    getAvailableQuarters() {
      const ids = new Set(this.sprints.filter(s => !this.isUnavailable(s)).map(s => s.quarterCode));
      return this.quarters.filter(q => ids.has(q.code));
    },

    getPastQuarters() {
      const ids = new Set(this.sprints.filter(s => this.isUnavailable(s)).map(s => s.quarterCode));
      return this.quarters.filter(q => ids.has(q.code)).slice().reverse();
    },

    getAvailableSprintsForQuarter(quarterCode) {
      return this.sprints.filter(s => s.quarterCode === quarterCode && !this.isUnavailable(s));
    },

    getPastSprintsForQuarter(quarterCode) {
      return this.sprints.filter(s => s.quarterCode === quarterCode && this.isUnavailable(s)).slice().reverse();
    },

    getSprintsForQuarter(quarterCode) {
      return this.sprints.filter(s => s.quarterCode === quarterCode);
    },

    selectFrom(sprint) {
      this.selectedFrom = sprint;
      this.selectedTo   = null;
      this.fromOpen     = false;
    },

    selectTo(sprint) {
      this.selectedTo = sprint;
      this.toOpen     = false;
    },

    isValidTo(sprint) {
      if (!this.selectedFrom) return false;
      if (sprint.code === this.selectedFrom.code) return true;
      return sprint.num > this.selectedFrom.num && sprint.isQuarterEnd;
    },

    hasValidToInQuarter(quarterCode) {
      return this.getSprintsForQuarter(quarterCode).some(s => this.isValidTo(s));
    },

    toSubLabel(sprint) {
      if (!this.selectedFrom) return '';
      if (sprint.code === this.selectedFrom.code) return 'Single sprint';
      if (sprint === this.sprints[this.sprints.length - 1]) return 'Rest of the season';
      const q = this.quarters.find(q => q.code === sprint.quarterCode);
      return 'End of ' + (q ? q.name : '');
    },

    renderHierarchy(abbreviate) {
      return renderStructureHierarchy(this.sprints, this.quarters, this.selectedFrom, this.selectedTo, abbreviate);
    },

    sprintAbbrev(name) {
      return abbreviateSprintName(name);
    }
  };
};

window.contestRenewal = function (data) {
  const d = data || window.__contestRenewalData || {};
  return {
    contestId:         d.contestId || '',
    contestName:        d.contestName || '',
    sprints:            d.sprints || window.__renewalSprints || [],
    quarters:           d.quarters || window.__renewalQuarters || [],
    fromCode:           d.fromCode || '',
    defaultToCode:      d.defaultToCode || '',
    toOptionCodes:      d.toOptionCodes || [],
    activeMemberCount:  d.activeMemberCount || 0,
    open:               false,
    structureOpen:      true,
    selectedTo:         d.defaultToCode || '',

    init() {
      // Reset to defaults whenever the modal opens, so a change abandoned by closing
      // without submitting doesn't linger the next time it's opened.
      this.$watch('open', (isOpen) => {
        if (isOpen) {
          this.selectedTo = this.defaultToCode;
          this.structureOpen = true;
        }
      });

      // Guard against the browser restoring this page (and its Alpine state) from
      // back/forward cache with the modal still open from before navigating away.
      window.addEventListener('pageshow', (e) => {
        if (e.persisted) this.open = false;
      });
    },

    get fromSprint() {
      return this.sprints.find(s => s.code === this.fromCode) || null;
    },

    get toOptions() {
      return this.sprints.filter(s => this.toOptionCodes.includes(s.code));
    },

    get selectedToSprint() {
      return this.sprints.find(s => s.code === this.selectedTo) || null;
    },

    get scoresResetLabel() {
      const from = this.fromSprint;
      return from ? 'Scores reset at ' + from.name + ' start (' + from.startDate + ')' : '';
    },

    toOptionLabel(option) {
      const label = option.name + ' • ' + option.endDate;
      return option.code === this.defaultToCode ? label + ' (default)' : label;
    },

    renderHierarchy(abbreviate) {
      return renderStructureHierarchy(this.sprints, this.quarters, this.fromSprint, this.selectedToSprint, abbreviate);
    },

    sprintAbbrev(name) {
      return abbreviateSprintName(name);
    }
  };
};

window.contestDetail = function () {
  const d = window.__contestDetailData || {};
  return {
    contestId:    d.contestId || '',
    segmentTree:  d.segmentTree || [],
    activeSegment: d.currentSegment || 'overall',
    dropdownOpen: false,
    sheetOpen:    false,
    loading:      false,
    expanded:     {},

    init() {
      window.leagueApp = this;
      this.expandRelevantQuarters();
    },

    // Auto-expand any LIVE quarter, plus whichever quarter contains the currently
    // selected segment, so the active selection is always visible without an extra click.
    expandRelevantQuarters() {
      const root = this.segmentTree[0];
      if (!root) return;

      // A contest whose own window is exactly one quarter has that quarter as the root
      // node itself (not nested under an "Overall" node) — expand the root in that case.
      if (root.nodeType === 'QUARTER') {
        const containsActive = root.id === this.activeSegment
          || (root.children && root.children.some(s => s.id === this.activeSegment));
        if (root.status === 'LIVE' || containsActive) this.expanded[root.id] = true;
        return;
      }

      if (!root.children) return;
      root.children.forEach(child => {
        if (child.status === 'LIVE') this.expanded[child.id] = true;
        if (child.id === this.activeSegment) this.expanded[child.id] = true;
        if (child.children && child.children.some(s => s.id === this.activeSegment)) {
          this.expanded[child.id] = true;
        }
      });
    },

    openMenu() {
      this.expandRelevantQuarters();
      if (window.innerWidth >= 768) {
        this.dropdownOpen = true;
      } else {
        this.sheetOpen = true;
      }
    },

    toggleQuarter(id) {
      this.expanded[id] = !this.expanded[id];
    },

    selectSegment(id) {
      this.dropdownOpen = false;
      this.sheetOpen    = false;
      if (this.activeSegment === id) return;
      this.activeSegment = id;
      this.loading = true;

      // Remembers the level, not the segment, so the next visit opens on whichever quarter or
      // sprint is current then. ContestDetailController reads it.
      const node = this.currentNode;
      if (node) {
        document.cookie = 'lt_contest_level=' + node.nodeType + '; Path=/contests/' + this.contestId
          + '; Max-Age=31536000; SameSite=Lax';
      }

      // Preserve other query params (e.g. `from`, used for back-nav) while
      // switching segment; a segment change resets pagination, so drop `page`.
      const params = new URLSearchParams(window.location.search);
      params.set('segment', id);
      params.delete('page');
      const url = '/contests/' + this.contestId + '?' + params.toString();

      htmx.ajax('GET', url, {
        target: '#leaderboard-content',
        swap:   'outerHTML'
      });
      history.pushState({}, '', url);
    },

    get currentNode() {
      const find = (nodes) => {
        for (const n of nodes) {
          if (n.id === this.activeSegment) return n;
          if (n.children && n.children.length) {
            const found = find(n.children);
            if (found) return found;
          }
        }
        return null;
      };
      return find(this.segmentTree) || this.segmentTree[0] || null;
    },

    get currentLabel() {
      const node = this.currentNode;
      if (!node) return 'Select';
      if (node.dateLabel) return node.label + ' · ' + node.dateLabel;
      return node.label;
    },

    get currentIcon() {
      const node = this.currentNode;
      return node ? statusIcon(node.status) : '';
    },

    shortcuts() {
      const root = this.segmentTree[0];
      if (!root) return [];
      if (root.nodeType === 'SPRINT') return [];

      const preferredNode = (nodes) => {
        return nodes.find(n => n.status === 'LIVE')
            || nodes.find(n => n.status === 'NEXT')
            || [...nodes].reverse().find(n => n.status === 'FINISHED')
            || nodes[0]
            || null;
      };

      if (root.nodeType === 'QUARTER') {
        const s = preferredNode(root.children || []);
        return [
          { key: 'Q', node: root },
          ...(s ? [{ key: 'S', node: s }] : [])
        ];
      }

      // OVERALL, whose current child is a quarter or a sprint on its own
      const child = preferredNode(root.children || []);
      const q = child && child.nodeType === 'QUARTER' ? child : null;
      const s = q ? preferredNode(q.children || []) : child;
      return [
        { key: 'O', node: root },
        ...(q ? [{ key: 'Q', node: q }] : []),
        ...(s ? [{ key: 'S', node: s }] : [])
      ];
    },

    getRankText(rank) {
      if (!rank) return '';
      const suffix = ['th', 'st', 'nd', 'rd'];
      const v = rank % 100;
      return rank + (suffix[(v - 20) % 10] || suffix[v] || suffix[0]);
    },

    getStatusText(node) {
      if (node.status === 'LIVE' && node.rank) {
        return 'Live: ' + this.getRankText(node.rank) +  ' 👀';
      }
      if (node.status === 'FINISHED') return 'Finished';
      if (node.status === 'NEXT' || node.status === 'FUTURE') {
        const start = node.dateLabel ? node.dateLabel.split(' – ')[0] : '';
        return start ? 'Starts ' + start : 'Upcoming';
      }
      return '';
    },

    renderMenu() {
      const root = this.segmentTree[0];
      if (!root) return '';
      let html = '<div class="divide-y divide-gray-100">';

      const renderSeason = (node) => {
        const isSelected = node.id === this.activeSegment;
        const highlight  = node.status === 'LIVE' ? 'border-l-4 border-green-500 bg-green-50' : '';
        const statusText = this.getStatusText(node);
        html += `
          <div data-testid="segment-pick" data-segment="${node.id}"
               class="px-4 py-3 cursor-pointer hover:bg-gray-50 ${highlight}"
               onclick="window.leagueApp.selectSegment('${node.id}')">
            <div class="flex items-center gap-2 mb-0.5">
              <span class="text-base">🏆</span>
              <span data-testid="segment-label" class="text-sm font-medium text-gray-900">${node.label}</span>
              ${isSelected ? '<span class="text-indigo-600 ml-auto text-sm">✓</span>' : ''}
            </div>
            <div class="text-xs text-gray-500">${node.gwLabel}${node.dateLabel ? ' · ' + node.dateLabel : ''}</div>
            ${statusText ? `<div class="text-xs mt-0.5 text-green-700 font-medium">${statusText}</div>` : ''}
          </div>`;
      };

      // A sprint directly under Overall: nothing to expand, so the whole row opens its board.
      const renderLooseSprint = (node) => {
        const isSelected = node.id === this.activeSegment;
        const isLive     = node.status === 'LIVE';
        const statusText = this.getStatusText(node);
        html += `
          <div data-testid="segment-pick" data-segment="${node.id}"
               class="px-4 py-3 cursor-pointer hover:bg-gray-50 ${isLive ? 'border-l-4 border-green-500 bg-green-50' : ''}"
               onclick="window.leagueApp.selectSegment('${node.id}')">
            <div class="flex items-center gap-2 mb-0.5">
              <span class="text-base">${statusIcon(node.status)}</span>
              <span data-testid="segment-label" class="text-sm font-medium text-gray-900">${node.label}</span>
              ${isSelected ? '<span class="text-indigo-600 ml-auto text-sm">✓</span>' : ''}
            </div>
            <div class="text-xs text-gray-500">${node.gwLabel}${node.dateLabel ? ' · ' + node.dateLabel : ''}</div>
            ${statusText ? `<div class="text-xs mt-0.5 ${isLive ? 'text-green-700 font-medium' : 'text-gray-400'}">${statusText}</div>` : ''}
          </div>`;
      };

      const renderQuarter = (node) => {
        const isExpanded  = !!this.expanded[node.id];
        const hasChildren = node.children && node.children.length > 0;
        const highlight   = node.status === 'LIVE' ? 'border-l-4 border-green-500 bg-green-50' : '';
        const statusText  = this.getStatusText(node);
        const isSelected  = node.id === this.activeSegment;
        const icon        = statusIcon(node.status);
        const sprintCount = hasChildren ? node.children.length : 0;
        const sprintHint  = (!isExpanded && hasChildren)
          ? `<span class="ml-auto text-xs text-gray-400 font-normal">${sprintCount} sprint${sprintCount !== 1 ? 's' : ''}</span>` : '';
        const chevron = `<svg class="w-4 h-4 shrink-0 transition-transform ${isExpanded ? 'rotate-90' : ''}" fill="none" stroke="currentColor" viewBox="0 0 24 24"><path stroke-linecap="round" stroke-linejoin="round" stroke-width="2" d="M9 5l7 7-7 7"/></svg>`;

        let sprintsHtml = '';
        if (isExpanded && hasChildren) {
          sprintsHtml = '<div class="mt-1.5 space-y-0.5">';
          const sortedSprints = (() => {
            const sprints = [...node.children];
            if (node.status === 'LIVE') {
              return [
                ...sprints.filter(s => s.status === 'LIVE'),
                ...sprints.filter(s => s.status === 'NEXT'),
                ...sprints.filter(s => s.status === 'FUTURE'),
                ...sprints.filter(s => s.status === 'FINISHED').reverse(),
              ];
            }
            return [...sprints].reverse();
          })();
          sortedSprints.forEach(sprint => {
            const sprintSelected  = sprint.id === this.activeSegment;
            const sprintHighlight = sprint.status === 'LIVE' ? 'bg-green-50' : '';
            const clickable       = sprint.status === 'LIVE' || sprint.status === 'FINISHED' || sprint.status === 'NEXT';
            const sprintStatus    = this.getStatusText(sprint);
            const sprintIcon      = sprint.status === 'LIVE' ? '🟢' : sprint.status === 'NEXT' ? '🎯' : '🏁';
            sprintsHtml += `
              <div data-testid="segment-pick" data-segment="${sprint.id}"
                   class="border-l-2 border-gray-200 ml-4 pl-3 py-1.5 rounded ${sprintHighlight} ${clickable ? 'cursor-pointer hover:bg-gray-50' : 'opacity-50'}"
                   ${clickable ? `onclick="event.stopPropagation(); window.leagueApp.selectSegment('${sprint.id}')"` : ''}>
                <div class="flex items-center gap-1.5 mb-0.5">
                  <span class="text-sm">${sprintIcon}</span>
                  <span data-testid="segment-label" class="text-sm font-medium text-gray-800">${sprint.label}</span>
                  ${sprintSelected ? '<span class="text-indigo-600 ml-auto text-sm">✓</span>' : ''}
                </div>
                <div class="text-xs text-gray-400">${sprint.gwLabel}${sprint.dateLabel ? ' · ' + sprint.dateLabel : ''}</div>
                ${sprintStatus ? `<div class="text-xs mt-0.5 ${sprint.status === 'LIVE' ? 'text-green-700 font-medium' : 'text-gray-400'}">${sprintStatus}</div>` : ''}
              </div>`;
          });
          sprintsHtml += '</div>';
        }

        html += `
          <div class="${highlight}">
            <div class="px-4 pt-3 ${isExpanded ? 'pb-2' : 'pb-0'}">
              <div data-testid="segment-toggle" data-segment="${node.id}"
                   class="flex items-center gap-2 mb-0.5 cursor-pointer select-none"
                   onclick="event.stopPropagation(); window.leagueApp.toggleQuarter('${node.id}')">
                ${chevron}
                <span class="text-base">${icon}</span>
                <span data-testid="segment-label" class="text-sm font-medium text-gray-900">${node.label}</span>
                ${isSelected && !sprintHint ? '<span class="text-indigo-600 ml-auto text-sm">✓</span>' : ''}
                ${sprintHint}
              </div>
              <div data-testid="segment-pick" data-segment="${node.id}"
                   class="pb-2.5 cursor-pointer rounded hover:bg-gray-50"
                   onclick="window.leagueApp.selectSegment('${node.id}')">
                <div class="text-xs text-gray-500">${node.gwLabel}${node.dateLabel ? ' · ' + node.dateLabel : ''}</div>
                ${statusText ? `<div class="text-xs mt-0.5 ${node.status === 'LIVE' ? 'text-green-700 font-medium' : 'text-gray-400'}">${statusText}</div>` : ''}
              </div>
              ${sprintsHtml}
            </div>
          </div>`;
      };

      const renderChild = (node) => node.nodeType === 'QUARTER' ? renderQuarter(node) : renderLooseSprint(node);

      if (root.nodeType === 'QUARTER') {
        renderQuarter(root);
      } else {
        // OVERALL
        renderSeason(root);
        if (root.children && root.children.length > 0) {
          const active   = root.children.filter(n => n.status === 'LIVE' || n.status === 'NEXT');
          const upcoming = root.children.filter(n => n.status === 'FUTURE');
          const past     = root.children.filter(n => n.status === 'FINISHED').reverse();
          [...active, ...upcoming].forEach(renderChild);
          if (past.length > 0) {
            html += `<div class="px-4 py-2 bg-gray-50 border-t border-gray-200">
              <span class="text-xs font-semibold text-gray-400 uppercase tracking-wide">Past</span>
            </div>`;
            past.forEach(renderChild);
          }
        }
      }

      html += '</div>';
      return html;
    }
  };
};
