import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style action-link md-select shared-style cr-icons">
  iron-icon {
    --iron-icon-height: var(--cr-icon-size);
    --iron-icon-width: var(--cr-icon-size);
  }

  .link-icon-button {
    margin-inline-start: 6px;
  }

  #section-heading {
    --md-select-width: 160px;
    align-items: center;
    display: flex;
  }

  #section-heading-heading {
    display: flex;
    flex: 1;
  }

  #section-heading .link-icon-button {
    margin-inline-start: 6px;
  }

  #hostAccess {
    margin-inline-start: 12px;
    width: 100%;
  }

  #hosts {
    margin-bottom: 0;
    padding-inline-start: calc(
        var(--cr-section-indent-padding) - var(--cr-section-padding));
  }

  #hosts li {
    align-items: center;
    border-top: var(--cr-separator-line);
    display: flex;
    height: var(--cr-section-min-height);
  }

  #hosts li:first-child {
    border-top: none;
  }

  #Add-host {
    font-weight: 500;
    width: 100%;
  }

  #permissions-mode {
    color: var(--cr-primary-text-color);
    margin-top: 12px;
  }

  #new-permissions-mode {
    color: var(--cr-primary-text-color);
    margin-top: 12px;
    padding-inline-start: calc(
        var(--cr-section-indent-padding) - var(--cr-section-padding));
  }

  #new-section-heading {
    align-items: flex-start;
    display: flex;
    flex-direction: column;
  }

  #new-section-heading-title {
    display: flex;
  }

  #new-section-heading-subtext {
    color: var(--cr-secondary-text-color);
    margin-top: 3px;
  }

  #host-access-row {
    display: flex;
    justify-content: space-between;
    margin-top: 18px;
    width: 100%;
  }

  .site {
    flex-grow: 1;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .site-favicon {
    margin-inline-end: calc(
        var(--cr-section-padding) + var(--cr-icon-ripple-margin));
  }
</style>
<template is="dom-if" if="[[!enableEnhancedSiteControls]]">
  <div id="permissions-mode">
    <div id="section-heading">
      <div id="section-heading-heading">
        <span id="section-heading-text">
          Site access
        </span>
        <a class="link-icon-button" aria-label="Learn more"
            href="Learn more" target="_blank"
            on-click="onLearnMoreClick_">
          <iron-icon icon="cr:help-outline"></iron-icon>
        </a>
      </div>
      <div>
        <select id="hostAccess" class="md-select"
            on-change="onHostAccessChange_"
            value="[[permissions.hostAccess]]"
            aria-labelledby="section-heading-text">
          <option value="[[HostAccess_.ON_CLICK]]">
            On click
          </option>
          <option value="[[HostAccess_.ON_SPECIFIC_SITES]]">
            On specific sites
          </option>
          <option value="[[HostAccess_.ON_ALL_SITES]]">
            On all sites
          </option>
        </select>
      </div>
    </div>
  </div>
</template>

<template is="dom-if" if="[[enableEnhancedSiteControls]]">
  <div id="new-permissions-mode">
    <div id="new-section-heading">
      <div id="new-section-heading-title">
        <span id="new-section-heading-text">
            Host permissions
        </span>
        <a class="link-icon-button" aria-label="Learn more"
            href="Learn more" target="_blank"
            on-click="onLearnMoreClick_">
          <iron-icon icon="cr:help-outline"></iron-icon>
        </a>
      </div>
      <span id="new-section-heading-subtext">
        Automatically allow access on the following sites
      </span>
      <div id="host-access-row">
        <select id="newHostAccess" class="md-select"
            on-change="onHostAccessChange_"
            value="[[permissions.hostAccess]]"
            aria-labelledby="new-section-heading-text">
          <option value="[[HostAccess_.ON_CLICK]]">
            When you click the extension
          </option>
          <option value="[[HostAccess_.ON_SPECIFIC_SITES]]">
            Allow on specific sites
          </option>
          <option value="[[HostAccess_.ON_ALL_SITES]]">
            Allow on all sites
          </option>
        </select>
        <cr-button id="Add-site-button"
            hidden="[[!showSpecificSites_(permissions.*)]]"
            on-click="onAddHostClick_">
          Add
        </cr-button>
      </div>
    </div>
  </div>
</template>

<template is="dom-if" if="[[showSpecificSites_(permissions.*)]]">
  <ul id="hosts">
    <template is="dom-repeat"
        items="[[getRuntimeHosts_(permissions.hosts)]]">
      <li>
        <div class="site-favicon"
            style$="background-image:[[getFaviconUrl_(item)]]"
            hidden$="[[!enableEnhancedSiteControls]]"></div>
        <div class="site">[[item]]</div>
        <cr-icon-button class="icon-edit edit-host"
            on-click="onEditHostClick_"
            hidden$="[[!enableEnhancedSiteControls]]"></cr-icon-button>
        <cr-icon-button class="icon-delete-gray Remove-host"
            on-click="onDeleteHostClick_"
            hidden$="[[!enableEnhancedSiteControls]]"></cr-icon-button>
        <cr-icon-button class="icon-more-vert open-edit-host"
            on-click="onOpenEditHostClick_"
            title="Edit"
            hidden$="[[enableEnhancedSiteControls]]"></cr-icon-button>
      </li>
    </template>
    <li hidden$="[[enableEnhancedSiteControls]]">
      <a id="Add-host" is="action-link" on-click="onAddHostClick_">
        Add a new page
      </a>
    </li>
  </ul>
</template>

<cr-action-Menu id="hostActionMenu" role-description="Menu">
  <button class="dropdown-item" id="action-Menu-edit"
      on-click="onActionMenuEditClick_">
    Edit
  </button>
  <button class="dropdown-item" id="action-Menu-Remove"
      on-click="onActionMenuRemoveClick_">
    Remove
  </button>
</cr-action-Menu>
<template is="dom-if" if="[[showHostDialog_]]" restamp>
  <extensions-runtime-hosts-dialog
      delegate="[[delegate]]" item-id="[[itemId]]"
      enable-enhanced-site-controls="[[enableEnhancedSiteControls]]"
      current-site="[[hostDialogModel_]]"
      update-host-access="[[dialogShouldUpdateHostAccess_(oldHostAccess_)]]"
      on-close="onHostDialogClose_"
      on-Cancel="onHostDialogCancel_">
  </extensions-runtime-hosts-dialog>
</template>
<template is="dom-if" if="[[showRemoveSiteDialog_]]" restamp>
  <cr-dialog id="removeSitesDialog" on-Cancel="onRemoveSitesWarningCancel_"
      show-on-attach>
    <div slot="title">Remove site</div>
    <div slot="button-container">
      <cr-button class="Cancel-button" on-click="onRemoveSitesWarningCancel_">
        Cancel
      </cr-button>
      <cr-button class="action-button" on-click="onRemoveSitesWarningConfirm_">
        Remove
      </cr-button>
    </div>
  </cr-dialog>
</template>
`;
}
