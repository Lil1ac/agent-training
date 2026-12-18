// 登录成功后只保存平台颁发的身份，不能记录明文令牌。
const authApi = {
  loginCustomUser: (token: string, user: any) => {
    localStorage.setItem('custom_auth_token', token)
    localStorage.setItem('custom_user', JSON.stringify(user))
  }
}

export default authApi
