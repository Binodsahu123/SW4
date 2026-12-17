// Copyright 2022 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

import 'https://kiwi-extensions.local/resources/cr_elements/cr_button/cr_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_radio_button/cr_radio_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/cr_radio_group/cr_radio_group.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_style_css.m.js';
import './strings.m.js';

import {CrButtonElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_button/cr_button.m.js';
import {CrDialogElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_dialog/cr_dialog.m.js';
import {I18nMixin} from 'https://kiwi-extensions.local/resources/js/i18n_mixin.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';

import {getTemplate} from './site_permissions_edit_permissions_dialog.html.js';
import {SiteSettingsDelegate} from './site_settings_mixin.js';

                                                              
      
                            
                            
    
 

const SitePermissionsEditPermissionsDialogElementBase =
    I18nMixin(PolymerElement);

export class SitePermissionsEditPermissionsDialogElement extends
    SitePermissionsEditPermissionsDialogElementBase {
  static get is() {
    return 'site-permissions-edit-permissions-dialog';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      delegate: Object,

      /**
       * The current siteSet for `site`, as stored in the backend. Specifies
       * whether `site` is a user specified permitted or restricted site.
       */
      originalSiteSet: String,

      /**
       * The url of the site whose permissions are currently being edited.
       */
      site: String,

      /**
       * The temporary siteSet for `site` as displayed in the dialog. Will be
       * saved to the backend when the dialog is submitted.
       */
      siteSet_: String,

      userSiteSetEnum_: {
        type: Object,
        value: chrome.developerPrivate.UserSiteSet,
      },
    };
  }

  delegate                      ;
  originalSiteSet                                     ;
  site        ;
          siteSet_                                     ;

           connectedCallback() {
    super.connectedCallback();
    this.siteSet_ = this.originalSiteSet;
  }

          onCancelClick_() {
    this.$.dialog.cancel();
  }

          onSubmitClick_() {
    if (this.siteSet_ === this.originalSiteSet) {
      this.$.dialog.close();
      return;
    }

    this.delegate.addUserSpecifiedSites(this.siteSet_, [this.site]).then(() => {
      this.$.dialog.close();
    });
  }

          computeDialogTitle_()         {
    return this.i18n('sitePermissionsEditPermissionsDialogTitle', this.site);
  }

          getPermittedSiteLabel_()         {
    return this.i18n('editSitePermissionsAllowAllExtensions', this.site);
  }

          getRestrictedSiteLabel_()         {
    return this.i18n('editSitePermissionsRestrictExtensions', this.site);
  }
}

                
                                   
                                               
                                                    
   
 

customElements.define(
    SitePermissionsEditPermissionsDialogElement.is,
    SitePermissionsEditPermissionsDialogElement);
