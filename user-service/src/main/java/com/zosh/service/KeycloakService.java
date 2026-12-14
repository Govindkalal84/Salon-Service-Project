package com.zosh.service;

import com.zosh.payload.dto.*;
import com.zosh.payload.response.TokenResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class
KeycloakService {

    private static final String KEYCLOAK_BASE_URL="https://lemur-18.cloud-iam.com/auth";
    private static final String KEYCLOAK_ADMIN_API=KEYCLOAK_BASE_URL+"/admin/realms/salon-auth-test/users";


    private  static final String TOKEN_URL=KEYCLOAK_BASE_URL+"/realms/salon-auth-test/protocol/openid-connect/token";

    private static final String CLIENT_ID="salon-app";
    private static final String CLIENT_SECRET="KehTI3vBOfxH0KZvVumUJ7iSh0CArWRP";

    private  static final String GRANT_TYPE="password";
    private  static final String scope="openid profile email";
    private  static  final  String username="admin";
    private  static  final  String password="Govind@123";
    private  static final  String clientId="2519b4a9-f3b1-465e-8247-cff93f89037e";


    private  final RestTemplate restTemplate;

    public void createUser(SignupDTO signupDTO) throws Exception{

        String ACCESS_TOKEN=getAdminAccessToken(username,
                password,
                GRANT_TYPE,null).getAccessToken();

        Credential credential=new Credential();
        credential.setTemporary(false);
        credential.setType("password");
        credential.setValue(signupDTO.getPassword());

        String fullName = signupDTO.getFullName();
        String firstName = signupDTO.getUsername();
        String lastName = "";
        if (fullName != null && !fullName.trim().isEmpty()) {
            String[] parts = fullName.trim().split("\\s+", 2);
            firstName = parts[0];
            if (parts.length > 1) {
                lastName = parts[1];
            }
        }
        if (lastName.trim().isEmpty()) {
            lastName = firstName;
        }

        UserRequest  userRequest=new UserRequest();
        userRequest.setUsername(signupDTO.getUsername());
        userRequest.setEmail(signupDTO.getEmail());
        userRequest.setEnabled(true);
        userRequest.setEmailVerified(true);
        userRequest.setFirstName(firstName);
        userRequest.setLastName(lastName);
        userRequest.getCredentials().add(credential);


        HttpHeaders headers=new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(ACCESS_TOKEN);

        HttpEntity<UserRequest> requestEntity=new HttpEntity<>(userRequest,headers);

        ResponseEntity<String> response=restTemplate.exchange(

                KEYCLOAK_ADMIN_API,
                HttpMethod.POST,
                requestEntity,
                String.class

        );
        if (response.getStatusCode()==HttpStatus.CREATED){

            System.out.println("user created successfully");

            KeycloakUserDTO user=fetchFirstUserByUsername(signupDTO.getUsername(),ACCESS_TOKEN);


            KeycloakRole role=getRoleByName(clientId,ACCESS_TOKEN,signupDTO.getRole().toString());

            List<KeycloakRole> roles=new ArrayList<>();
            roles.add(role);

            assignRoleToUser(user.getId(),
                    clientId,
                    roles,
                    ACCESS_TOKEN);

        }
        else {
            System.out.println("user creation failed");
            throw new Exception(response.getBody());
        }

    }
    public TokenResponse getAdminAccessToken(String username,
                                             String password,
                                             String grantType,
                                             String refreshToken) throws Exception {

        HttpHeaders headers=new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> requestBody=new LinkedMultiValueMap<>();
        requestBody.add("grant_type",grantType);
        requestBody.add("username",username);
        requestBody.add("password",password);
        requestBody.add("refresh_token",refreshToken);
        requestBody.add("client_id",CLIENT_ID);
        requestBody.add("client_secret",CLIENT_SECRET);
        requestBody.add("scope",scope);


        HttpEntity<MultiValueMap<String,String>> requestEntity=
                new HttpEntity<>(requestBody,headers);

        ResponseEntity<TokenResponse> response=restTemplate.exchange(

                TOKEN_URL,
                HttpMethod.POST,
                requestEntity,
                TokenResponse.class

        );
        if(response.getStatusCode()==HttpStatus.OK && response.getBody()!=null){

            return response.getBody();

        }
        throw new Exception("Failed to obtain access token");

    }

    public KeycloakRole getRoleByName(String clientId,
                                      String token,
                                      String role) {

        String url=KEYCLOAK_BASE_URL+"/admin/realms/salon-auth-test/clients/"+clientId+"/roles/"+role;

        HttpHeaders headers=new HttpHeaders();
        headers.set("Authorization", "Bearer "+token);
        headers.setContentType(MediaType.APPLICATION_JSON);



        HttpEntity<Void> requestEntity=
                new HttpEntity<>(headers);

        ResponseEntity<KeycloakRole> response=restTemplate.exchange(

                url,
                HttpMethod.GET,
                requestEntity,
                KeycloakRole.class

        );
            return response.getBody();
    }

    public KeycloakUserDTO fetchFirstUserByUsername(String username, String token) throws Exception {

        String url=KEYCLOAK_BASE_URL+"/admin/realms/salon-auth-test/users?username="+username;

        HttpHeaders headers=new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);



        HttpEntity<String> requestEntity=
                new HttpEntity<>(headers);

        ResponseEntity<KeycloakUserDTO[]> response=restTemplate.exchange(

                url,
                HttpMethod.GET,
                requestEntity,
                KeycloakUserDTO[].class

        );
        KeycloakUserDTO[] users=response.getBody();
        if (users!=null && users.length>0) {
            return users[0];
        }

         throw new Exception("user not found with username "+username);
    }

    public void assignRoleToUser(String userId,
                                 String clientId,
                                 List<KeycloakRole> roles,
                                 String token) throws Exception {


        String url=KEYCLOAK_BASE_URL+"/admin/realms/salon-auth-test/users/"+userId+"/role-mappings/clients/"+clientId;

        HttpHeaders headers=new HttpHeaders();
        headers.setBearerAuth(token);
        headers.setContentType(MediaType.APPLICATION_JSON);



        HttpEntity<List<KeycloakRole>> requestEntity=
                new HttpEntity<>(roles,headers);


        try {
            ResponseEntity<String> response=restTemplate.exchange(

                    url,
                    HttpMethod.POST,
                    requestEntity,
                    String.class

            );

        }catch (Exception e){
            throw  new Exception("Failed to assign new role"+e.getMessage());
        }

    }



    public KeycloakUserDTO fetchUserProfileByJwt(String token
                                 ) throws Exception {


        String url=KEYCLOAK_BASE_URL+"/realms/salon-auth-test/protocol/openid-connect/userinfo";

        HttpHeaders headers=new HttpHeaders();
        headers.set("Authorization", token);
        headers.setContentType(MediaType.APPLICATION_JSON);



        HttpEntity<String> requestEntity=
                new HttpEntity<>(headers);


        try {
            ResponseEntity<KeycloakUserDTO> response=restTemplate.exchange(

                    url,







                    HttpMethod.GET,
                    requestEntity,
                    KeycloakUserDTO.class

            );
            return response.getBody();

        }catch (Exception e){
            throw  new Exception("Failed to get user info"+e.getMessage());
        }

    }

    public KeycloakUserDTO fetchFirstUserByEmail(String email, String token) {
        try {
            String encodedEmail = URLEncoder.encode(email, StandardCharsets.UTF_8);
            String url = KEYCLOAK_BASE_URL + "/admin/realms/salon-auth-test/users?email=" + encodedEmail + "&exact=true";

            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(token);
            headers.setContentType(MediaType.APPLICATION_JSON);

            ResponseEntity<KeycloakUserDTO[]> response = restTemplate.exchange(
                    url,
                    HttpMethod.GET,
                    new HttpEntity<>(headers),
                    KeycloakUserDTO[].class
            );
            KeycloakUserDTO[] users = response.getBody();
            if (users != null && users.length > 0) {
                return users[0];
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    public void resetUserPassword(String userId, String newPassword, String adminToken) throws Exception {
        String url = KEYCLOAK_BASE_URL + "/admin/realms/salon-auth-test/users/" + userId + "/reset-password";
        Credential credential = new Credential();
        credential.setTemporary(false);
        credential.setType("password");
        credential.setValue(newPassword);

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(adminToken);
        headers.setContentType(MediaType.APPLICATION_JSON);

        restTemplate.exchange(url, HttpMethod.PUT, new HttpEntity<>(credential, headers), String.class);
    }

    public String ensureSocialUser(SignupDTO signupDTO) throws Exception {
        String adminToken = getAdminAccessToken(username, password, GRANT_TYPE, null).getAccessToken();

        KeycloakUserDTO existing = null;
        if (signupDTO.getEmail() != null) {
            existing = fetchFirstUserByEmail(signupDTO.getEmail(), adminToken);
        }
        if (existing == null && signupDTO.getUsername() != null) {
            try {
                existing = fetchFirstUserByUsername(signupDTO.getUsername(), adminToken);
            } catch (Exception ignored) {
            }
        }

        if (existing == null) {
            createUser(signupDTO);
            return signupDTO.getUsername();
        }

        try {
            KeycloakRole role = getRoleByName(clientId, adminToken, signupDTO.getRole().toString());
            if (role != null) {
                assignRoleToUser(existing.getId(), clientId, List.of(role), adminToken);
            }
        } catch (Exception ignored) {
            // Role may already be assigned
        }

        return existing.getUsername() != null ? existing.getUsername() : signupDTO.getUsername();
    }

    public String getKeycloakIdpAuthorizationUrl(String provider, String redirectUri, String state) {
        String encodedRedirect = URLEncoder.encode(redirectUri, StandardCharsets.UTF_8);
        String encodedState = URLEncoder.encode(state != null ? state : "", StandardCharsets.UTF_8);
        String encodedScope = URLEncoder.encode(scope, StandardCharsets.UTF_8);
        String idpAlias = "linkedin".equalsIgnoreCase(provider) ? "linkedin-openid-connect" : provider.toLowerCase();

        return KEYCLOAK_BASE_URL + "/realms/salon-auth-test/protocol/openid-connect/auth"
                + "?client_id=" + URLEncoder.encode(CLIENT_ID, StandardCharsets.UTF_8)
                + "&response_type=code"
                + "&scope=" + encodedScope
                + "&redirect_uri=" + encodedRedirect
                + "&state=" + encodedState
                + "&kc_idp_hint=" + URLEncoder.encode(idpAlias, StandardCharsets.UTF_8);
    }

    public TokenResponse exchangeAuthorizationCode(String code, String redirectUri) throws Exception {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);

        MultiValueMap<String, String> requestBody = new LinkedMultiValueMap<>();
        requestBody.add("grant_type", "authorization_code");
        requestBody.add("code", code);
        requestBody.add("redirect_uri", redirectUri);
        requestBody.add("client_id", CLIENT_ID);
        requestBody.add("client_secret", CLIENT_SECRET);

        ResponseEntity<TokenResponse> response = restTemplate.exchange(
                TOKEN_URL,
                HttpMethod.POST,
                new HttpEntity<>(requestBody, headers),
                TokenResponse.class
        );
        if (response.getStatusCode() == HttpStatus.OK && response.getBody() != null) {
            return response.getBody();
        }
        throw new Exception("Failed to exchange Keycloak authorization code");
    }

}
