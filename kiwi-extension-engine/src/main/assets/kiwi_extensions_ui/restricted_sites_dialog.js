// Copyright 2022 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

import 'https://kiwi-extensions.local/resources/cr_elements/cr_button/cr_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_style_css.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_vars_css.m.js';
import 'https://kiwi-extensions.local/resources/polymer/v3_0/iron-icon/iron-icon.js';
import './strings.m.js';
import './shared_style.css.js';

import {CrDialogElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import {I18nMixin} from 'https://kiwi-extensions.local/resources/js/i18n_mixin.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';

import {getTemplate} from './restricted_sites_dialog.html.js';

                                                         
      
                            
    
 

const ExtensionsRestrictedSitesDialogElementBase = I18nMixin(PolymerElement);

export class ExtensionsRestrictedSitesDialogElement extends
    ExtensionsRestrictedSitesDialogElementBase {
  static get is() {
    return 'extensions-restricted-sites-dialog';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      firstRestrictedSite: {type: String, value: ''},
    };
  }

  firstRestrictedSite        ;

  isOpen()          {
    return this.$.dialog.open;
  }

  wasConfirmed()          {
    return this.$.dialog.getNative().returnValue === 'success';
  }

          onCancelClick_() {
    this.$.dialog.cancel();
  }

          onSubmitClick_() {
    this.$.dialog.close();
  }

          getDialogTitle_()         {
    return this.i18n('matchingRestrictedSitesTitle', this.firstRestrictedSite);
  }

          getDialogWarning_()         {
    return this.i18n(
        'matchingRestrictedSitesWarning', this.firstRestrictedSite);
  }
}

                
                                   
                                         
                                               
   
 

customElements.define(
    ExtensionsRestrictedSitesDialogElement.is,
    ExtensionsRestrictedSitesDialogElement);
