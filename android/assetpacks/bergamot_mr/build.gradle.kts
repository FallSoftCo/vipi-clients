plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_mr")
    dynamicDelivery { deliveryType.set("on-demand") }
}
