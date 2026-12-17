import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style">
  cr-radio-group {
    width: 100%;
  }
</style>
<cr-dialog id="dialog" show-on-attach>
  <div slot="title">[[computeDialogTitle_(site)]]</div>
  <div slot="body">
    <cr-radio-group selected="{{siteSet_}}">
      <cr-radio-button
          name="[[userSiteSetEnum_.PERMITTED]]"
          label="[[getPermittedSiteLabel_(site)]]">
      </cr-radio-button>
      <cr-radio-button
          name="[[userSiteSetEnum_.RESTRICTED]]"
          label="[[getRestrictedSiteLabel_(site)]]">
      </cr-radio-button>
    </cr-radio-group>
  </div>
  <div slot="button-container">
    <cr-button class="cancel-button" on-click="onCancelClick_">
      cancel
    </cr-button>
    <cr-button class="action-button" id="submit" on-click="onSubmitClick_">
      save
    </cr-button>
  </div>
</cr-dialog>
`;
}
