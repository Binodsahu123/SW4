// Copyright 2022 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.

import 'https://kiwi-extensions.local/resources/cr_elements/cr_icon_button/cr_icon_button.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/shared_style_css.m.js';
import './shared_style.css.js';
import './shared_vars.css.js';
import './site_permissions_site_group.js';

import {CrIconButtonElement} from 'https://kiwi-extensions.local/resources/cr_elements/cr_icon_button/cr_icon_button.m.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';

import {navigation, Page} from './navigation_helper.js';
import {getTemplate} from './site_permissions_by_site.html.js';
import {SiteSettingsDelegate} from './site_settings_mixin.js';

                                                         
      
                                     
    
 

export class ExtensionsSitePermissionsBySiteElement extends PolymerElement {
  static get is() {
    return 'extensions-site-permissions-by-site';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      delegate: Object,

      siteGroups_: {
        type: Array,
        value: () => [],
      },
    };
  }

  delegate                      ;
          siteGroups_                                     ;

           ready() {
    // TODO(crbug.com/1253673): Observe for changes in extension host
    // permissions.
    super.ready();
    this.refreshUserAndExtensionSites_();
    this.delegate.getUserSiteSettingsChangedTarget().addListener(
        this.refreshUserAndExtensionSites_.bind(this));
  }

          refreshUserAndExtensionSites_() {
    this.delegate.getUserAndExtensionSitesByEtld().then(sites => {
      this.siteGroups_ = sites;
    });
  }

          onCloseButtonClick_() {
    navigation.navigateTo({page: Page.SITE_PERMISSIONS});
  }
}

                
                                   
                                          
                                               
   
 

customElements.define(
    ExtensionsSitePermissionsBySiteElement.is,
    ExtensionsSitePermissionsBySiteElement);
