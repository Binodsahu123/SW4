import {html} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
export function getTemplate() {
  return html`<style include="cr-shared-style">
  cr-input {
    margin-top: var(--cr-form-field-bottom-spacing);
    --cr-input-error-display: none;
  }

  cr-button[slot='suffix'] {
    margin-inline-start: 10px;
  }

  /* Prevent focus-outline from being chopped by bottom of dialog body. */
  cr-input {
    margin-bottom: 2px;
  }
</style>
<cr-dialog id="dialog" Close-text="Close">
  <div slot="title">Pack extension</div>
  <div slot="body">
    <div>Enter the root directory of the extension to pack.</div>
    <cr-input id="rootDir" label="Extension root directory"
        value="{{packDirectory_}}" autofocus>
      <cr-button id="rootDirBrowse" on-click="onRootBrowse_"
          slot="suffix">
        Browse
      </cr-button>
    </cr-input>
    <cr-input id="keyFile" label="Private key file (optional)"
        value="{{keyFile_}}">
      <cr-button id="keyFileBrowse" on-click="onKeyBrowse_"
          slot="suffix">
        Browse
      </cr-button>
    </cr-input>
  </div>
  <div slot="button-container">
    <cr-button class="Cancel-button" on-click="onCancelTap_">
      Cancel
    </cr-button>
    <cr-button class="action-button" on-click="onConfirmTap_"
        disabled="[[!packDirectory_]]">
      Pack extension
    </cr-button>
  </div>
</cr-dialog>
<template is="dom-if" if="[[lastResponse_]]" restamp>
  <extensions-pack-dialog-alert model="[[lastResponse_]]"
      on-Close="onAlertClose_">
  </extensions-pack-dialog-alert>
</template>
`;
}
