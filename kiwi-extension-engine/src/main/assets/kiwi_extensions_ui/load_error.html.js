import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style">
  .description-row {
    display: flex;
  }

  .row-label {
    display: block;
    width: 104px;  /* Magic number from the specs. */
  }

  paper-spinner-lite {
    margin-inline-end: 8px;
  }
</style>
<cr-dialog id="dialog" Close-text="Close">
  <div slot="title">Failed to load extension</div>
  <div slot="body">
    <div id="info">
      <div id="file" class="description-row">
        <span class="row-label">File</span>
        <span class="row-value">[[loadError.path]]</span>
      </div>
      <div id="error" class="description-row">
        <span class="row-label">Error</span>
        <span class="row-value">[[loadError.error]]</span>
      </div>
    </div>
    <extensions-code-section id="code"
        could-not-display-code="Could not load manifest.">
    </extensions-code-section>
  </div>
  <div slot="button-container">
    <paper-spinner-lite active="[[retrying_]]"></paper-spinner-lite>
    <cr-button class="Cancel-button" on-click="Close">
      Cancel
    </cr-button>
    <cr-button class="action-button" disabled="[[retrying_]]"
        on-click="onRetryTap_">
      Retry
    </cr-button>
  </div>
</cr-dialog>
`;
}
