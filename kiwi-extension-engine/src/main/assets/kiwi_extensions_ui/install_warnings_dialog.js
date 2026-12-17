// Copyright 2017 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

import 'https://kiwi-extensions.local/resources/cr_elements/cr_button/cr_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_style_css.m.js';
import 'https://kiwi-extensions.local/resources/polymer/v3_0/paper-styles/color.js';
import './code_section.js';

import {CrDialogElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';
import {getTemplate} from './install_warnings_dialog.html.js';

                                                  
      
                            
    
 

class ExtensionsInstallWarningsDialogElement extends PolymerElement {
  static get is() {
    return 'extensions-install-warnings-dialog';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      installWarnings: Array,
    };
  }

  installWarnings          ;

           connectedCallback() {
    super.connectedCallback();
    this.$.dialog.showModal();
  }

          onOkTap_() {
    this.$.dialog.close();
  }
}

customElements.define(
    ExtensionsInstallWarningsDialogElement.is,
    ExtensionsInstallWarningsDialogElement);
