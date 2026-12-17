// Copyright 2015 The Chromium Authors. All rights reserved.
// Use of this source code is governed by a BSD-style license that can be
// found in the LICENSE file.
import 'https://kiwi-extensions.local/resources/cr_elements/cr_icons_css.m.js';
import 'https://kiwi-extensions.local/resources/cr_elements/hidden_style_css.m.js';
import 'https://kiwi-extensions.local/resources/polymer/v3_0/iron-selector/iron-selector.js';
import 'https://kiwi-extensions.local/resources/polymer/v3_0/paper-ripple/paper-ripple.js';
import 'https://kiwi-extensions.local/resources/polymer/v3_0/paper-styles/color.js';

import {IronSelectorElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/iron-selector/iron-selector.js';
import {PolymerElement} from 'https://kiwi-extensions.local/resources/polymer/v3_0/polymer/polymer_bundled.min.js';

import {navigation, Page} from './navigation_helper.js';
import {getTemplate} from './sidebar.html.js';

                                           
      
                                     
                                    
                                   
    
 

export class ExtensionsSidebarElement extends PolymerElement {
  static get is() {
    return 'extensions-sidebar';
  }

  static get template() {
    return getTemplate();
  }

  static get properties() {
    return {
      enableEnhancedSiteControls: Boolean,
    };
  }

  enableEnhancedSiteControls         ;

           ready() {
    super.ready();
    this.setAttribute('role', 'navigation');
  }

           connectedCallback() {
    super.connectedCallback();

    const page = navigation.getCurrentPage().page;
    let selectIndex = 0;
    if (page === Page.SITE_PERMISSIONS ||
        page === Page.SITE_PERMISSIONS_ALL_SITES) {
      selectIndex = 1;
    } else if (page === Page.SHORTCUTS) {
      selectIndex = 2;
    }
    this.$.sectionMenu.select(selectIndex);
  }

          onLinkTap_(e       ) {
    e.preventDefault();
    navigation.navigateTo(
        {page: ((e.target               ).dataset['path']        )});
    this.dispatchEvent(
        new CustomEvent('close-drawer', {bubbles: true, composed: true}));
  }

          onMoreExtensionsTap_() {
    chrome.metricsPrivate.recordUserAction('Options_GetMoreExtensions');
  }
}

                
                                   
                                                   
   
 

customElements.define(ExtensionsSidebarElement.is, ExtensionsSidebarElement);
