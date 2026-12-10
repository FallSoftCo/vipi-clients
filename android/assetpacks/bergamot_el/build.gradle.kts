plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_el")
    dynamicDelivery { deliveryType.set("on-demand") }
}
