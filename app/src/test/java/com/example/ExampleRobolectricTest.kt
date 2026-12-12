package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.email.ImapAccountConfig
import com.example.data.email.ImapCredentialStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Yowi", appName)
  }

  @Test
  fun `imap credential store saves reads and deletes credentials`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val store = ImapCredentialStore(context)
    store.clearAll()

    val config = ImapAccountConfig(
      accountId = "imap_alice_gmail.com",
      emailAddress = "alice@gmail.com",
      host = "imap.gmail.com",
      port = 993,
      useStartTls = false,
      password = "abcd efgh ijkl mnop"
    )
    store.saveConfig(config)
    assertTrue(store.hasConfig(config.accountId))

    val loaded = store.getConfig(config.accountId)
    assertNotNull(loaded)
    assertEquals("alice@gmail.com", loaded?.emailAddress)
    assertEquals("imap.gmail.com", loaded?.host)
    assertEquals(993, loaded?.port)
    assertEquals("abcd efgh ijkl mnop", loaded?.password)

    store.deleteConfig(config.accountId)
    assertFalse(store.hasConfig(config.accountId))
    assertNull(store.getConfig(config.accountId))
  }
}
