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
<cr-dialog id="dialog" close-text="close">
  <div slot="title">loadErrorHeading</div>
  <div slot="body">
    <div id="info">
      <div id="file" class="description-row">
        <span class="row-label">loadErrorFileLabel</span>
        <span class="row-value">[[loadError.path]]</span>
      </div>
      <div id="error" class="description-row">
        <span class="row-label">loadErrorErrorLabel</span>
        <span class="row-value">[[loadError.error]]</span>
      </div>
    </div>
    <extensions-code-section id="code"
        could-not-display-code="loadErrorCouldNotLoadManifest">
    </extensions-code-section>
  </div>
  <div slot="button-container">
    <paper-spinner-lite active="[[retrying_]]"></paper-spinner-lite>
    <cr-button class="cancel-button" on-click="close">
      cancel
    </cr-button>
    <cr-button class="action-button" disabled="[[retrying_]]"
        on-click="onRetryTap_">
      loadErrorRetry
    </cr-button>
  </div>
</cr-dialog>
`;
}
